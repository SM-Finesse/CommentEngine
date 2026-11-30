package com.commentengine.engine;

import com.commentengine.api.Item;
import com.commentengine.api.ItemSentence;
import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.commentengine.api.SectionRequest;
import com.commentengine.api.SectionResponse;
import com.commentengine.api.SectionStatus;
import com.commentengine.api.Versions;
import com.commentengine.engine.SentenceWriter.Written;
import com.commentengine.engine.check.CheckCode;
import com.commentengine.engine.check.SentenceChecker;
import com.commentengine.engine.check.TemplateKind;
import com.commentengine.engine.prompt.PromptBuilder;
import com.commentengine.engine.prompt.PromptTemplates;
import com.commentengine.engine.prompt.Template;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * light · section 흐름 (설계서 6장). 분야를 모른다: 칩이 보낸 항목으로 틀을 채우고, 만들고, 검사한다.
 * <ul>
 *   <li>마감 = 받은 때 + deadline_ms − 300ms (응답을 만들어 돌려줄 여유)</li>
 *   <li>검사에 떨어진 것은 에러가 아니라 200 (light는 failed[] · summary null, section은 status failed)</li>
 *   <li>생성 장애는 요청 전체를 그 에러로 (부분 결과를 버림)</li>
 * </ul>
 */
public final class CommentService {

    /** 응답 versions.engine. 동작을 바꾸면 올린다 */
    public static final String ENGINE_VERSION = "0.2.0";
    /** 응답을 만들어 돌려줄 여유 */
    static final Duration RESPONSE_MARGIN = Duration.ofMillis(300);

    private final PromptTemplates templates;
    private final PromptBuilder builder;
    private final SentenceWriter writer;
    private final String modelName;
    private final Map<TemplateKind, SentenceChecker> checkers = new EnumMap<>(TemplateKind.class);

    public CommentService(PromptTemplates templates, PromptBuilder builder, SentenceWriter writer, String modelName) {
        this.templates = templates;
        this.builder = builder;
        this.writer = writer;
        this.modelName = modelName;
        for (TemplateKind kind : TemplateKind.values()) {
            checkers.put(kind, new SentenceChecker(templates.get(kind).check()));
        }
    }

    /** light: 항목마다 한 문장 + 요약 하나, 동시에 */
    public LightResponse light(LightRequest req, Instant received) {
        Instant deadline = deadline(received, req.deadlineMs());
        List<Item> items = req.items();
        requireUniqueKeys(items);

        // 항목마다 한 문장 (검사 항목 = 그 항목) + 요약 하나 (검사 항목 = 전부). 요약 틀은 문장 결과를 쓰지 않아 기다릴 필요가 없다
        List<Callable<Written>> jobs = new ArrayList<>();
        for (Item item : items) {
            jobs.add(() -> write(TemplateKind.SENTENCE, builder.sentence(req.context(), item),
                    List.of(item), GenerationKind.LIGHT, deadline, item.key()));
        }
        jobs.add(() -> write(TemplateKind.SUMMARY, builder.summary(req.context(), items),
                items, GenerationKind.LIGHT, deadline, "summary"));

        List<Written> results = runAll(jobs);

        List<ItemSentence> sentences = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        Map<CheckCode, Integer> checks = new EnumMap<>(CheckCode.class);
        for (int i = 0; i < items.size(); i++) {
            Written w = results.get(i);
            merge(checks, w.checks());
            if (w.passed()) {
                sentences.add(new ItemSentence(items.get(i).key(), w.text(), w.attempts()));
            } else {
                failed.add(items.get(i).key());
            }
        }
        Written summary = results.get(items.size());
        merge(checks, summary.checks());

        String prompt = version(TemplateKind.SENTENCE) + "+" + version(TemplateKind.SUMMARY);
        return new LightResponse(summary.text(), sentences, failed, names(checks), versions(prompt));
    }

    /** section: 한 번에 글 하나 */
    public SectionResponse section(SectionRequest req, Instant received) {
        Instant deadline = deadline(received, req.deadlineMs());
        requireUniqueKeys(req.items());

        Written w = write(TemplateKind.SECTION, builder.section(req.context(), req.section(), req.items()),
                req.items(), GenerationKind.SECTION, deadline, "section " + req.section().key());

        Map<CheckCode, Integer> checks = new EnumMap<>(CheckCode.class);
        merge(checks, w.checks());
        return new SectionResponse(
                w.passed() ? w.text() : "",
                w.passed() ? SectionStatus.OK : SectionStatus.FAILED,
                w.attempts(),
                names(checks),
                versions(version(TemplateKind.SECTION)));
    }

    /** GET /v1/info: 틀 3개 version을 + 로 이음 */
    public Versions info() {
        return versions(version(TemplateKind.SENTENCE) + "+" + version(TemplateKind.SUMMARY) + "+"
                + version(TemplateKind.SECTION));
    }

    private Written write(TemplateKind kind, List<Message> messages, List<Item> checked, GenerationKind generationKind,
                          Instant deadline, String label) {
        Template t = templates.get(kind);
        return writer.write(messages, t.decoding(), checkers.get(kind), checked, kind, generationKind, deadline, label);
    }

    /**
     * 모두 동시에 돌리고 결과를 넣은 순서대로 돌려준다 (끝난 순서가 아님).
     * 하나라도 생성 장애면 나머지를 멈추고(cancel) 그 에러를 던진다 — 줄에 남아 ServerGate를 잡고 있지 않게.
     */
    private static List<Written> runAll(List<Callable<Written>> jobs) {
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        try {
            CompletionService<Written> done = new ExecutorCompletionService<>(pool);
            List<Future<Written>> futures = new ArrayList<>();
            for (Callable<Written> job : jobs) {
                futures.add(done.submit(job));
            }
            for (int i = 0; i < jobs.size(); i++) {
                Future<Written> next = done.take();
                try {
                    next.get();
                } catch (ExecutionException e) {
                    futures.forEach(f -> f.cancel(true));
                    if (e.getCause() instanceof RuntimeException re) {
                        throw re;
                    }
                    throw new IllegalStateException(e.getCause());
                }
            }
            List<Written> results = new ArrayList<>();
            for (Future<Written> f : futures) {
                results.add(f.resultNow());
            }
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw EngineFailure.timeout("요청 처리 중 끊김");
        } finally {
            pool.shutdownNow(); // 기다리지 않는다. 멈춘 작업은 finally에서 ServerGate 자리를 돌려놓는다
        }
    }

    private static Instant deadline(Instant received, int deadlineMs) {
        return received.plusMillis(deadlineMs).minus(RESPONSE_MARGIN);
    }

    /** 계약: items[].key 는 겹치지 않음 */
    private static void requireUniqueKeys(List<Item> items) {
        Set<String> seen = new HashSet<>();
        for (Item item : items) {
            if (!seen.add(item.key())) {
                throw new InvalidPayloadException("items[].key 가 겹침");
            }
        }
    }

    private static void merge(Map<CheckCode, Integer> into, Map<CheckCode, Integer> from) {
        from.forEach((code, n) -> into.merge(code, n, Integer::sum));
    }

    /** 응답 checks: CheckCode 이름 → 횟수 (CheckCode 순서). 없으면 {} */
    private static Map<String, Integer> names(Map<CheckCode, Integer> checks) {
        Map<String, Integer> out = new LinkedHashMap<>();
        checks.forEach((code, n) -> out.put(code.name(), n));
        return out;
    }

    private String version(TemplateKind kind) {
        return templates.get(kind).version();
    }

    private Versions versions(String prompt) {
        return new Versions(ENGINE_VERSION, prompt, modelName);
    }
}
