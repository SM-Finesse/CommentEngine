package com.finesse.chess.api;

import com.finesse.chess.calc.ChessAnalysisOutcome;
import com.finesse.chess.calc.ChessCalculatorFacade;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 통계 = Lichess → 지표 (chess-calc). 결과는 통계 캐시에 둔다(열쇠 = 소문자 유저명@시간 규칙).
 * 테트리스 칩과 같은 방식 — 같은 열쇠의 동시 요청은 한 번만 만들고, 실패는 남기지 않는다. 유지 시간은 설정값.
 */
@Service
public class StatsService {

    private final ChessCalculatorFacade facade;
    private final AsyncCache<String, ChessAnalysisOutcome> cache;

    public StatsService(ChessCalculatorFacade facade,
                        @Value("${stats.cache.ttl}") Duration ttl,
                        @Value("${stats.cache.max-size}") long maxSize) {
        this.facade = facade;
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(ttl)
                .maximumSize(maxSize)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .buildAsync();
    }

    /** @param perf 시간 규칙, null이면 주력 */
    public ChessAnalysisOutcome analyze(String username, String perf) {
        String key = username.toLowerCase(Locale.ROOT) + "@" + (perf == null ? "" : perf);
        CompletableFuture<ChessAnalysisOutcome> f = cache.get(key, (k, executor) ->
                CompletableFuture.supplyAsync(() -> facade.analyze(username, perf), executor));
        try {
            return f.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re; // LichessException 등 — ApiErrorHandler가 화면 코드로 바꾼다
            }
            throw e;
        }
    }

    /** 시험용 */
    void clear() {
        cache.synchronous().invalidateAll();
    }
}
