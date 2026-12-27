package com.finesse.composite.heavy;

import com.finesse.composite.heavy.HeavyEvents.ChapterResult;
import com.finesse.composite.MeasureSeed;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** heavy 챕터 사전을 시작할 때 한 번 읽고, 스트림에 필요한 캐시·스레드를 준비한다 (설정 heavy.*) */
@Configuration
public class HeavyConfiguration {

    private static final Logger log = LoggerFactory.getLogger(HeavyConfiguration.class);

    @Bean
    HeavyChapters heavyChapters(@Value("${heavy.chapters-file}") String file,
                                @Value("${measure.seed:}") String measureSeed) {
        HeavyChapterBook book = HeavyChapterBook.load(Path.of(file));
        log.info("heavy 챕터 사전 {} — 챕터 {}개", book.version(), book.chapters().size());
        Long seed = MeasureSeed.parse(measureSeed);
        if (seed != null) {
            log.warn("measure.seed={}: heavy 비교 표현을 (씨앗, 유저, 통계 시각, 챕터)로 고름 (측정용)", seed);
        }
        // java.util.Random은 여러 스레드가 같이 써도 된다. 측정용 씨앗이 있으면 요청마다 새로 만든다
        return new HeavyChapters(book, new Random(), seed);
    }

    /** 챕터 key → ok 결과 (ok만 넣는다 — HeavyStream) */
    @Bean
    Cache<String, Map<String, ChapterResult>> heavyCache(@Value("${heavy.cache.ttl}") Duration ttl,
                                                       @Value("${heavy.cache.max-size}") long maxSize) {
        return Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(maxSize).build();
    }

    /** 챕터 호출과 통계 받기 — 가상 스레드 (엔진 호출을 기다리는 동안 스레드를 붙잡아도 싸다) */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService heavyCallers() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /** ping과 마감 깨우기 */
    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService heavyScheduler() {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "heavy-ping");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean
    HeavyStream heavyStream(HeavyChapters chapters, Cache<String, Map<String, ChapterResult>> heavyCache,
                            ExecutorService heavyCallers, ScheduledExecutorService heavyScheduler,
                            @Value("${heavy.deadline-seconds}") long deadlineSeconds,
                            @Value("${heavy.parallel-sections}") int parallelSections,
                            @Value("${heavy.ping-seconds}") long pingSeconds) {
        return new HeavyStream(chapters, heavyCache,
                new HeavyStream.Settings(Duration.ofSeconds(deadlineSeconds), parallelSections, Duration.ofSeconds(pingSeconds)),
                heavyCallers, heavyScheduler);
    }
}
