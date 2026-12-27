package com.commentengine.engine;

import com.commentengine.api.Degree;
import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.Section;
import com.commentengine.engine.prompt.PromptBuilder;
import com.commentengine.engine.prompt.PromptTemplates;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 설정(config-repo/comment-engine.yml 의 engine.*)을 엔진 부품에 넘긴다.
 * 틀은 빈을 만들 때 읽고, 시험용 항목으로 한 번 조립까지 해 본다 — 틀이 잘못되면 요청 때 500이 아니라 엔진이 뜨지 않는다.
 */
@Configuration
public class EngineConfiguration {

    private static final Logger log = LoggerFactory.getLogger(EngineConfiguration.class);

    @Bean
    GenerationSettings generationSettings(
            @Value("${engine.servers}") String servers,
            @Value("${engine.connect-timeout-ms}") long connectTimeoutMs,
            @Value("${engine.call-timeout-ms}") long callTimeoutMs,
            @Value("${engine.exclude-seconds}") long excludeSeconds,
            @Value("${engine.max-attempts}") int maxAttempts,
            @Value("${engine.gate.permits}") int permits) {
        GenerationSettings settings = new GenerationSettings(GenerationSettings.split(servers),
                Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(callTimeoutMs),
                Duration.ofSeconds(excludeSeconds), maxAttempts, permits);
        log.info("생성 서버 {}", settings.servers());
        return settings;
    }

    /** 측정용 seed · 프롬프트 로그. 설정이 없으면 둘 다 꺼짐 (지금과 같음) */
    @Bean
    MeasureSettings measureSettings(@Value("${engine.measure.seed:}") String seed,
                                    @Value("${engine.measure.log-prompts:false}") boolean logPrompts) {
        MeasureSettings measure = new MeasureSettings(MeasureSettings.parseSeed(seed), logPrompts);
        if (measure.seedOn()) {
            log.warn("engine.measure.seed={}: 생성 서버에 측정용 seed를 보냄 (측정용)", measure.seed());
        }
        if (measure.logPrompts()) {
            log.warn("engine.measure.log-prompts=true: 생성 서버에 보내는 프롬프트를 로그 {}에 남김 (측정용)",
                    MeasureSettings.PROMPT_LOGGER);
        }
        return measure;
    }

    @Bean
    GenerationClient generationClient(GenerationSettings settings, MeasureSettings measure) {
        return new GenerationClient(settings, measure);
    }

    @Bean
    PromptTemplates promptTemplates(@Value("${engine.prompts-dir}") String promptsDir) {
        Path dir = Path.of(promptsDir);
        PromptTemplates templates = PromptTemplates.load(dir);
        log.info("프롬프트 틀을 읽음 {}", dir.toAbsolutePath().normalize());
        return templates;
    }

    @Bean
    PromptBuilder promptBuilder(PromptTemplates templates) {
        PromptBuilder builder = new PromptBuilder(templates);
        tryAssemble(builder);
        return builder;
    }

    @Bean
    SentenceWriter sentenceWriter(GenerationClient client) {
        return new SentenceWriter(client);
    }

    @Bean
    CommentService commentService(PromptTemplates templates, PromptBuilder builder, SentenceWriter writer,
                                  @Value("${engine.model-name}") String modelName) {
        return new CommentService(templates, builder, writer, modelName);
    }

    /**
     * 시험용 항목으로 틀 3개를 한 번씩 조립해 본다. 모든 강도 · insufficient · 규칙 · 설명이 있는 경우까지 채워서,
     * 틀에 모르는 칸이나 빠진 degree_rules가 있으면 여기서 IllegalStateException → 엔진이 뜨지 않는다.
     */
    static void tryAssemble(PromptBuilder builder) {
        EngineContext context = new EngineContext("시작 확인", List.of("시작 확인 규칙"));
        List<Item> items = new ArrayList<>();
        for (Degree degree : Degree.values()) {
            Item item = new Item("probe-" + degree.name(), "시작 확인 지표", "시작 확인 뜻", "+1", "시작 확인 방향",
                    degree, "insufficient", List.of("시작 확인 항목 규칙"), List.of());
            builder.sentence(context, item);
            items.add(item);
        }
        builder.summary(context, items);
        builder.section(context, new Section("probe", "시작 확인 제목", "시작 확인 설명"), items);
    }
}
