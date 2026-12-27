package com.finesse.chess.api;

import com.commentengine.api.ItemSentence;
import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.finesse.chess.calc.ChessAnalysisOutcome;
import com.finesse.chess.calc.ChessStatResult;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * light 코멘트 흐름 — 테트리스 칩 LightCommentService와 같은 순서.
 * <ol>
 *   <li>통계 ({@link StatsService}, 통계 캐시)</li>
 *   <li>통계가 끝난 때부터 마감 30초</li>
 *   <li>코멘트 캐시(열쇠 = 유저명@시간 규칙@수집 시각)에 없으면 만든다: 콜드스타트·고른 지표 0개는 엔진을 부르지 않는다</li>
 *   <li>엔진이 못 만든 항목·요약은 칩 대체 문장으로 채우고, 대체 문장이 섞인 응답은 캐시에 남기지 않는다</li>
 * </ol>
 * {@code light.cache.coalesce=false}(측정용, 기본 true)면 코멘트 캐시를 거치지 않는다: 같은 열쇠의 동시 요청도 하나로 합치지 않고
 * 요청마다 엔진을 부르며, 결과도 남기지 않는다 (테트리스 칩과 같은 스위치, MSA 논문 S3).
 */
@Service("chessCommentService")
public class CommentService {

    private static final Logger log = LoggerFactory.getLogger(CommentService.class);

    static final String SOURCE = "Lichess";
    static final String COLD_START_SUMMARY = "최근 대국 기록이 부족해 하이라이트를 표시할 수 없습니다.";
    static final String NO_HIGHLIGHT_SUMMARY = "이번 전적에서는 AI 코멘트로 짚을 지표를 고르지 못했습니다.";
    static final String FALLBACK_SUMMARY = "체스 전적에서 눈에 띄는 점을 정리했습니다.";

    record Computed(ChessCommentResponse response, boolean cacheable) {
    }

    private final StatsService stats;
    private final EngineClient engine;
    private final long deadlineMs;
    private final int reliableSampleGames;
    private final AsyncCache<String, Computed> cache;
    private final boolean coalesce;

    public CommentService(StatsService stats, EngineClient engine, ChessConfiguration.ChessProperties properties,
                          @Value("${light.deadline-seconds}") long deadlineSeconds,
                          @Value("${light.cache.ttl}") Duration ttl,
                          @Value("${light.cache.max-size}") long maxSize,
                          @Value("${light.cache.coalesce:true}") boolean coalesce) {
        this.stats = stats;
        this.engine = engine;
        this.deadlineMs = deadlineSeconds * 1000;
        this.reliableSampleGames = properties.calc().reliableSampleGames();
        this.coalesce = coalesce;
        if (!coalesce) {
            log.warn("light.cache.coalesce=false: 캐시·동시 요청 합치기 끔 (측정용)");
        }
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(ttl)
                .maximumSize(maxSize)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .buildAsync();
    }

    public ChessCommentResponse light(String username, String perf) {
        ChessAnalysisOutcome outcome = stats.analyze(username, perf);
        long statsDone = System.nanoTime();
        if (!coalesce) {
            return compute(outcome, statsDone).response(); // 측정용: 합치지도 남기지도 않음
        }
        String key = username.toLowerCase(Locale.ROOT) + "@" + outcome.meta().perf() + "@" + outcome.meta().collectedAt();
        CompletableFuture<Computed> f = cache.get(key, (k, executor) ->
                CompletableFuture.supplyAsync(() -> compute(outcome, statsDone), executor));
        Computed computed;
        try {
            computed = f.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re; // EngineCallException 등 — 실패한 값은 캐시에 남지 않음
            }
            throw e;
        }
        if (!computed.cacheable()) {
            cache.synchronous().invalidate(key);
        }
        return computed.response();
    }

    /** 엔진에 보낼 요청 (엔진은 부르지 않음 — QA용). 보낼 항목이 없으면 null */
    public LightRequest engineRequest(String username, String perf) {
        ChessAnalysisOutcome outcome = stats.analyze(username, perf);
        if (!(outcome instanceof ChessAnalysisOutcome.Analyzed a)) {
            noMetricsIfEmpty(outcome);
            return null;
        }
        List<ChessLightItems.Pick> picks = ChessLightItems.picks(a.result());
        return picks.isEmpty() ? null : ChessLightItems.request(picks, (int) deadlineMs, reliableSampleGames);
    }

    /** 시험용 */
    void clearCache() {
        cache.synchronous().invalidateAll();
    }

    private Computed compute(ChessAnalysisOutcome outcome, long statsDone) {
        String speed = outcome.meta().perf();
        if (!(outcome instanceof ChessAnalysisOutcome.Analyzed a)) {
            noMetricsIfEmpty(outcome);
            return new Computed(new ChessCommentResponse(COLD_START_SUMMARY, List.of(), speed, 0, SOURCE), true);
        }
        ChessStatResult result = a.result();
        List<ChessLightItems.Pick> picks = ChessLightItems.picks(result);
        if (picks.isEmpty()) {
            return new Computed(new ChessCommentResponse(NO_HIGHLIGHT_SUMMARY, List.of(), speed, 0, SOURCE), false);
        }
        long remaining = deadlineMs - (System.nanoTime() - statsDone) / 1_000_000;
        LightRequest request = ChessLightItems.request(picks, (int) Math.max(0, remaining), reliableSampleGames);
        LightResponse response = engine.light(request);
        log.info("light 엔진 응답: 항목 {}개 중 failed {}, checks {}, versions {}",
                picks.size(), response.failed(), response.checks(), response.versions());
        return assemble(picks, response, speed);
    }

    /**
     * 대국 기록이 없으면 422 NO_METRICS (Python 칩과 같음) — 어느 시간 규칙에도 판수가 없거나, 기간 안에 쓸 게임이 0판.
     * 몇 판이라도 있으면 콜드스타트 200
     */
    private static void noMetricsIfEmpty(ChessAnalysisOutcome outcome) {
        boolean noPerf = outcome.meta().perf() == null;
        boolean noUsable = outcome instanceof ChessAnalysisOutcome.ColdStart c
                && !"ACCUMULATED".equals(c.stage()) && outcome.meta().usableGames() == 0;
        if (noPerf || noUsable) {
            throw new ChessApiException(422, "NO_METRICS", "대국 기록이 없어 지표를 만들 수 없습니다");
        }
    }

    /** 엔진 응답 → 화면 응답. 고른 순서대로 key로 짝짓고(엔진 순서를 믿지 않음), 빈 자리는 대체 문장 */
    static Computed assemble(List<ChessLightItems.Pick> picks, LightResponse result, String speed) {
        Map<String, ItemSentence> byKey = new HashMap<>();
        int maxAttempts = 0;
        if (result.items() != null) {
            for (ItemSentence s : result.items()) {
                if (s != null && s.key() != null) {
                    byKey.putIfAbsent(s.key(), s);
                    maxAttempts = Math.max(maxAttempts, s.attempts());
                }
            }
        }
        Set<String> failed = result.failed() == null ? Set.of() : new HashSet<>(result.failed());
        List<ChessCommentResponse.Highlight> highlights = new ArrayList<>();
        int fallbacks = 0;
        for (ChessLightItems.Pick p : picks) {
            ItemSentence s = byKey.get(p.key());
            String sentence;
            if (failed.contains(p.key()) || s == null || s.sentence() == null || s.sentence().isBlank()) {
                sentence = ChessLightItems.fallbackSentence(p);
                fallbacks++;
            } else {
                sentence = s.sentence();
            }
            highlights.add(new ChessCommentResponse.Highlight(p.key(), ChessLightItems.METRICS.get(p.key()).label(),
                    ChessLightItems.valueText(p.key(), p.value()), sentence));
        }
        String summary = result.summary();
        if (summary == null || summary.isBlank()) {
            summary = FALLBACK_SUMMARY;
            fallbacks++;
        }
        if (fallbacks > 0) {
            log.info("light: 대체 문장 {}개가 섞여 캐시하지 않음", fallbacks);
        }
        boolean cacheable = fallbacks == 0 && highlights.size() == ChessLightItems.MAX;
        return new Computed(new ChessCommentResponse(summary, List.copyOf(highlights), speed, maxAttempts, SOURCE),
                cacheable);
    }
}
