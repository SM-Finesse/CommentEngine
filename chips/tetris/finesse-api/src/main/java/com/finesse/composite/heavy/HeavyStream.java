package com.finesse.composite.heavy;

import com.commentengine.api.SectionRequest;
import com.finesse.composite.heavy.HeavyEvents.ChapterResult;
import com.finesse.composite.heavy.HeavyEvents.Done;
import com.finesse.tetris.api.StatsResponse;
import com.github.benmanes.caffeine.cache.Cache;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * heavy 스트림 흐름 (조각 9 지침 2.3) — 모놀리식 {@code CommentService.computeHeavyStreaming}·{@code finishHeavyStream}을 옮긴 것.
 * <ol>
 *   <li>콜드스타트 → 8챕터 모두 failed, done. 엔진 안 부름</li>
 *   <li>캐시에 있는 ok 챕터는 바로 보냄</li>
 *   <li>rivals → {@link RivalsFootnote} 문장으로 바로 ok</li>
 *   <li>보낼 항목이 없는 챕터 → 바로 ok + {@link HeavyChapters#NO_DATA}</li>
 *   <li>나머지 → {@link SectionCaller}. 한 번에 parallel-sections개까지만, deadline_ms는 부를 때마다 남은 시간</li>
 *   <li>결과가 오는 대로 보냄 / ping-seconds마다 ping</li>
 *   <li>전체 마감(통계 뒤 deadline-seconds) → 아직 안 온 챕터는 timeout으로 채우고 done, complete. 늦게 온 결과는 버림</li>
 * </ol>
 * 지킬 것 (모놀리식 주석의 이유 그대로):
 * <ul>
 *   <li>보내기와 마감 처리를 <b>한 락</b>으로 묶는다 → 챕터당 정확히 1번, done 뒤에 챕터가 나가지 않음 (putIfAbsent)</li>
 *   <li>마감까지 스레드를 붙잡고 기다리지 않는다 (completeOnTimeout) — 동시 heavy가 늘어도 스레드가 모자라지 않게</li>
 *   <li>화면이 닫혀도 엔진 호출은 끝까지 하고 캐시에는 넣는다</li>
 * </ul>
 */
public class HeavyStream {

    private static final Logger log = LoggerFactory.getLogger(HeavyStream.class);

    /** 엔진 계약상 deadline_ms 범위 */
    static final int MIN_DEADLINE_MS = 1000;
    static final int MAX_DEADLINE_MS = 120_000;

    /**
     * @param deadline         통계가 끝난 때부터 전체 마감 (heavy.deadline-seconds)
     * @param parallelSections 한 스트림에서 한 번에 부르는 section 수 (heavy.parallel-sections)
     * @param ping             ping 간격 (heavy.ping-seconds)
     */
    public record Settings(Duration deadline, int parallelSections, Duration ping) {
    }

    private final HeavyChapters chapters;
    private final Cache<String, Map<String, ChapterResult>> cache;
    private final Settings settings;
    /** 챕터 호출 — 가상 스레드 */
    private final ExecutorService callers;
    /** ping과 마감 깨우기 */
    private final ScheduledExecutorService scheduler;

    public HeavyStream(HeavyChapters chapters, Cache<String, Map<String, ChapterResult>> cache, Settings settings,
                       ExecutorService callers, ScheduledExecutorService scheduler) {
        this.chapters = chapters;
        this.cache = cache;
        this.settings = settings;
        this.callers = callers;
        this.scheduler = scheduler;
    }

    /** 스트림을 열자마자 보내는 start — 통계를 받기 전에 보내 화면이 "첫 이벤트 없음"으로 끊지 않게 (모놀리식 sendStart) */
    public static void start(HeavyEvents events) {
        events.start(HeavyChapters.CHAPTER_ORDER.size());
    }

    /** 캐시 열쇠 — light(조각 8)와 같은 username@updated_at. 통계가 새로 계산되면 열쇠가 바뀐다 */
    public static String cacheKey(StatsResponse stats) {
        return stats.username() + "@" + stats.updatedAt();
    }

    /**
     * 스트림 하나를 돌린다. 바로 돌아오고, 돌려준 future는 complete()까지 끝나면 완료된다 (시험용).
     *
     * @param statsDoneNanos 통계가 끝난 시각 (System.nanoTime) — 전체 마감은 여기서부터
     */
    public CompletableFuture<Void> run(StatsResponse stats, long statsDoneNanos, HeavyEvents events, SectionCaller caller) {
        if (stats.coldStart()) {
            List<ChapterResult> results = HeavyChapters.CHAPTER_ORDER.stream()
                    .map(id -> new ChapterResult(id, ChapterResult.FAILED, null, 0))
                    .toList();
            sendAllAndComplete(events, results);
            return CompletableFuture.completedFuture(null);
        }
        String key = cacheKey(stats);
        Map<String, ChapterResult> cachedOk = Optional.ofNullable(cache.getIfPresent(key)).orElse(Map.of());
        if (cachedOk.size() == HeavyChapters.CHAPTER_ORDER.size()) {
            sendAllAndComplete(events, HeavyChapters.CHAPTER_ORDER.stream().map(cachedOk::get).toList());
            return CompletableFuture.completedFuture(null);
        }
        return new Run(stats, statsDoneNanos, events, caller, key, cachedOk).go();
    }

    /** 다 준비된 결과(콜드스타트·전부 캐시)를 한 번에 보내고 닫는다 */
    private static void sendAllAndComplete(HeavyEvents events, List<ChapterResult> results) {
        for (ChapterResult r : results) {
            if (!events.chapter(r)) {
                events.complete();
                return;
            }
        }
        events.done(done(results, 0));
        events.complete();
    }

    static Done done(List<ChapterResult> results, long elapsedMs) {
        List<String> failed = results.stream().filter(r -> !r.ok()).map(ChapterResult::chapterId).toList();
        return new Done(results.size() - failed.size(), failed, new Done.Meta(elapsedMs));
    }

    /** 스트림 하나의 상태 */
    private final class Run {

        private final StatsResponse stats;
        private final HeavyEvents events;
        private final SectionCaller caller;
        private final String key;
        private final Map<String, ChapterResult> cachedOk;
        private final long deadlineNanos;
        /** 보내기·마감 처리를 묶는 락 */
        private final Object lock = new Object();
        /** 챕터 → 보낸 결과 (putIfAbsent로 챕터당 한 번) */
        private final Map<String, ChapterResult> collected = new ConcurrentHashMap<>();
        /** 캐시에 넣지 않는 ok 챕터 (NO_DATA) */
        private final Set<String> noCache = ConcurrentHashMap.newKeySet();
        private final AtomicBoolean clientGone = new AtomicBoolean();
        private final Semaphore slots = new Semaphore(settings.parallelSections());
        private long startedMillis;

        Run(StatsResponse stats, long statsDoneNanos, HeavyEvents events, SectionCaller caller,
            String key, Map<String, ChapterResult> cachedOk) {
            this.stats = stats;
            this.events = events;
            this.caller = caller;
            this.key = key;
            this.cachedOk = cachedOk;
            this.deadlineNanos = statsDoneNanos + settings.deadline().toNanos();
        }

        CompletableFuture<Void> go() {
            startedMillis = System.currentTimeMillis();
            Map<String, SectionRequest> toCall = new LinkedHashMap<>();
            synchronized (lock) {
                for (String id : HeavyChapters.CHAPTER_ORDER) {
                    ChapterResult ready = cachedOk.get(id);
                    if (ready == null && "rivals".equals(id)) {
                        ready = new ChapterResult(id, ChapterResult.OK, RivalsFootnote.of(stats.rivals()), 0);
                    }
                    if (ready == null) {
                        // 엔진에 보낼 항목이 없는 챕터는 바로 NO_DATA (캐시에는 넣지 않음 — 다음 통계에는 값이 있을 수 있음)
                        Optional<SectionRequest> request = chapters.request(id, stats, MIN_DEADLINE_MS);
                        if (request.isEmpty()) {
                            ready = new ChapterResult(id, ChapterResult.OK, HeavyChapters.NO_DATA, 0);
                            noCache.add(id);
                        } else {
                            toCall.put(id, request.get());
                        }
                    }
                    if (ready != null) {
                        collected.put(id, ready);
                        send(ready);
                    }
                }
            }

            ScheduledFuture<?> ping = scheduler.scheduleAtFixedRate(this::ping,
                    settings.ping().toMillis(), settings.ping().toMillis(), TimeUnit.MILLISECONDS);

            List<CompletableFuture<Void>> calls = new ArrayList<>();
            toCall.forEach((id, request) -> calls.add(CompletableFuture
                    .supplyAsync(() -> callOne(request), callers)
                    .exceptionally(e -> {
                        log.warn("heavy 챕터 {} 호출 중 예외 — failed로 처리: {}", id, e.toString());
                        return SectionOutcome.failed(0);
                    })
                    .thenAccept(outcome -> arrive(id, outcome))));

            long leftMillis = Math.max(0, (deadlineNanos - System.nanoTime()) / 1_000_000);
            CompletableFuture<Void> finished = new CompletableFuture<>();
            // 마감까지 스레드를 붙잡지 않는다 — 다 끝나거나 마감이 되면 깨어나 마무리
            CompletableFuture.allOf(calls.toArray(CompletableFuture<?>[]::new))
                    .completeOnTimeout(null, leftMillis, TimeUnit.MILLISECONDS)
                    .whenComplete((ignored, error) -> {
                        ping.cancel(false);
                        try {
                            finish();
                        } finally {
                            finished.complete(null);
                        }
                    });
            return finished;
        }

        /** 남은 시간으로 deadline_ms를 다시 만들어 부른다. 남은 시간이 1초 미만이면 부르지 않고 timeout */
        private SectionOutcome callOne(SectionRequest request) {
            try {
                slots.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return SectionOutcome.timeout();
            }
            try {
                long left = (deadlineNanos - System.nanoTime()) / 1_000_000;
                if (left < MIN_DEADLINE_MS) {
                    return SectionOutcome.timeout();
                }
                int deadlineMs = (int) Math.min(left, MAX_DEADLINE_MS);
                return caller.call(new SectionRequest(request.context(), request.section(), request.items(), deadlineMs));
            } finally {
                slots.release();
            }
        }

        /** 결과가 오는 대로 보낸다. 마감에 이미 timeout으로 채운 챕터면 버린다 */
        private void arrive(String id, SectionOutcome outcome) {
            ChapterResult result = switch (outcome.kind()) {
                case OK -> new ChapterResult(id, ChapterResult.OK, outcome.text(), outcome.attempts());
                case FAILED -> new ChapterResult(id, ChapterResult.FAILED, null, outcome.attempts());
                case TIMEOUT -> new ChapterResult(id, ChapterResult.TIMEOUT, null, null);
            };
            synchronized (lock) {
                if (collected.putIfAbsent(id, result) != null) {
                    return;
                }
                send(result);
            }
        }

        private void ping() {
            synchronized (lock) {
                if (!clientGone.get() && !events.ping()) {
                    clientGone.set(true);
                }
            }
        }

        /** 마감(또는 전부 도착): 안 온 챕터는 timeout으로 채워 보내고 done, ok만 캐시, complete */
        private void finish() {
            long elapsedMs = System.currentTimeMillis() - startedMillis;
            List<ChapterResult> results = new ArrayList<>();
            synchronized (lock) {
                for (String id : HeavyChapters.CHAPTER_ORDER) {
                    ChapterResult timeout = new ChapterResult(id, ChapterResult.TIMEOUT, null, null);
                    ChapterResult existing = collected.putIfAbsent(id, timeout);
                    if (existing == null) {
                        send(timeout);
                    }
                    results.add(existing != null ? existing : timeout);
                }
                if (!clientGone.get()) {
                    events.done(done(results, elapsedMs));
                }
            }
            Map<String, ChapterResult> ok = new HashMap<>();
            for (ChapterResult r : results) {
                if (r.ok() && !noCache.contains(r.chapterId())) {
                    ok.put(r.chapterId(), r);
                }
            }
            if (!ok.isEmpty()) {
                cache.put(key, Map.copyOf(ok));
            }
            Done summary = done(results, elapsedMs);
            log.info("heavy 스트림 끝: {}ms, ok {}개 (캐시 재사용 {}개), 실패 {}",
                    elapsedMs, summary.completed(), cachedOk.size(), summary.failedChapters());
            events.complete();
        }

        /** 락 안에서만 부른다 */
        private void send(ChapterResult r) {
            if (!clientGone.get() && !events.chapter(r)) {
                clientGone.set(true); // 화면이 닫힘 — 더 보내지 않는다 (엔진 호출은 계속, 캐시에는 넣음)
            }
        }
    }
}
