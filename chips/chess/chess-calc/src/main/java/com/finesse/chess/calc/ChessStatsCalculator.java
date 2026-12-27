package com.finesse.chess.calc;

import com.finesse.chess.calc.calculator.AfterLossCalculator;
import com.finesse.chess.calc.calculator.ClockCalculator;
import com.finesse.chess.calc.calculator.ComebackCalculator;
import com.finesse.chess.calc.calculator.EngineDeltaCalculator;
import com.finesse.chess.calc.calculator.OpeningCalculator;
import com.finesse.chess.calc.calculator.RatingTrendCalculator;
import com.finesse.chess.calc.calculator.RecentFormCalculator;
import com.finesse.chess.calc.calculator.ResultSummaryCalculator;
import com.finesse.chess.calc.calculator.StrengthSplitCalculator;
import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.collector.LichessUser;
import com.finesse.chess.calc.domain.ExcludeReason;
import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results;
import com.finesse.chess.calc.highlight.HighlightJudge;
import com.finesse.chess.calc.highlight.HighlightJudgement;
import com.finesse.chess.calc.highlight.HighlightSelector;
import com.finesse.chess.calc.highlight.HighlightSettings;
import com.finesse.chess.calc.preprocess.GameFilter;
import com.finesse.chess.calc.preprocess.GameNormalizer;
import com.finesse.chess.calc.preprocess.OpponentPseudonymizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 받은 응답 → 지표 (설계서 6단계 Facade의 계산 부분). 네트워크를 쓰지 않는 순수 계산이라
 * <b>저장한 응답 파일을 그대로 넣어 기대값과 비교하는 단위 시험</b>(측정 조건 「지표 동일성」)이 이 클래스를 부른다.
 * 칩과 독립 앱이 같은 클래스를 쓴다.
 */
public final class ChessStatsCalculator {

    /** color_split을 내는 색별 최소 판수 (설계서 6.1절) */
    static final int MIN_COLOR_GAMES = 3;

    private final ChessCalcSettings settings;
    private final HighlightSettings highlightSettings;
    private final HighlightJudge judge;
    private final HighlightSelector selector;

    public ChessStatsCalculator(ChessCalcSettings settings, HighlightSettings highlightSettings) {
        this.settings = settings;
        this.highlightSettings = highlightSettings;
        this.judge = new HighlightJudge(highlightSettings);
        this.selector = new HighlightSelector(highlightSettings);
    }

    public ChessCalcSettings settings() {
        return settings;
    }

    /**
     * @param user        호출 1 응답
     * @param games       호출 2 응답 (최신순이 아니어도 된다 — 여기서 다시 정렬)
     * @param username    본인 유저명 (본인 색 판별에만 쓰고 결과에 넣지 않는다)
     * @param perf        분석한 시간 규칙. null이면 판수가 없는 것
     * @param collectedAt 받은 시각 (결과 메타에 그대로)
     */
    public ChessAnalysisOutcome calculate(LichessUser user, List<LichessGame> games, String username, String perf,
                                          Instant collectedAt) {
        int threshold = settings.coldStartThreshold();
        if (perf == null || user.games(perf) < threshold) {
            return new ChessAnalysisOutcome.ColdStart(meta(perf, 0, List.of(), new EnumMap<>(ExcludeReason.class),
                    collectedAt), "ACCUMULATED", null);
        }
        Map<ExcludeReason, Integer> excluded = new EnumMap<>(ExcludeReason.class);
        List<LichessGame> kept = new ArrayList<>();
        for (LichessGame g : games) {
            Optional<ExcludeReason> reason = GameFilter.reason(g, username);
            if (reason.isPresent()) {
                excluded.merge(reason.get(), 1, Integer::sum);
            } else {
                kept.add(g);
            }
        }
        // 최신순, 같은 시각이면 gameId 오름차순 — 가명도 이 순서로 매긴다 (결정성)
        kept.sort(Comparator.comparingLong((LichessGame g) -> g.createdAt()).reversed()
                .thenComparing(LichessGame::id, Comparator.nullsLast(Comparator.naturalOrder())));
        OpponentPseudonymizer pseudonyms = new OpponentPseudonymizer();
        List<GameRecord> records = kept.stream().map(g -> GameNormalizer.normalize(g, username, pseudonyms)).toList();

        ChessAnalysisOutcome.Meta meta = meta(perf, games.size(), records, excluded, collectedAt);
        if (games.size() < threshold) {
            return new ChessAnalysisOutcome.ColdStart(meta, "WINDOW",
                    records.isEmpty() ? null : RecentFormCalculator.calculate(records, settings.trendRatio()));
        }
        if (records.size() < threshold) {
            return new ChessAnalysisOutcome.ColdStart(meta, "CLEANED",
                    records.isEmpty() ? null : RecentFormCalculator.calculate(records, settings.trendRatio()));
        }
        return new ChessAnalysisOutcome.Analyzed(meta, result(user, perf, records));
    }

    private ChessStatResult result(LichessUser user, String perf, List<GameRecord> records) {
        int min = settings.minAnalysedGames();
        Results.ResultSummary summary = ResultSummaryCalculator.calculate(records);
        LichessUser.Perf p = user.perf(perf);
        Results.RatingTrend trend = RatingTrendCalculator.calculate(records, settings.trendRatio(),
                p == null ? null : p.rating());
        Results.RecentForm form = RecentFormCalculator.calculate(records, settings.trendRatio());
        Results.EngineDeltas engine = EngineDeltaCalculator.calculate(records, min);
        Results.StrengthSplit strength = StrengthSplitCalculator.calculate(records);
        Double colorSplit = ResultSummaryCalculator.colorSplit(summary, MIN_COLOR_GAMES);
        Results.Comeback comeback = ComebackCalculator.calculate(records, settings.comebackEvalCp(),
                settings.comebackStartPly());
        Results.ClockStats clock = ClockCalculator.calculate(records, settings.timeTroubleRatio(), min);
        Results.AfterLoss afterLoss = AfterLossCalculator.calculate(records, settings.sessionGapMinutes(), min);
        Results.Openings openings = OpeningCalculator.calculate(records);

        Map<String, Double> values = new LinkedHashMap<>();
        values.put("delta_accuracy", engine.accuracy().delta());
        values.put("delta_acpl", engine.acpl().delta());
        values.put("delta_blunders", engine.blunders().delta());
        values.put("delta_opening_accuracy", engine.openingAccuracy().delta());
        values.put("delta_middlegame_accuracy", engine.middlegameAccuracy().delta());
        values.put("delta_endgame_accuracy", engine.endgameAccuracy().delta());
        values.put("color_split", colorSplit);
        values.put("strength_split", strength.strengthSplit());
        values.put("delta_clock_end", clock.deltaClockEnd());
        values.put("after_loss_delta", afterLoss.afterLossDelta());
        HighlightJudgement judged = judge.judge(values, new HighlightJudge.ComebackCounts(
                comeback.opportunities(), comeback.won(), comeback.againstOpportunities(), comeback.againstLost()));
        HighlightJudgement withPicks = new HighlightJudgement(judged.rangesVersion(), judged.metrics(),
                selector.select(judged.metrics()));

        Map<String, Integer> samples = new LinkedHashMap<>();
        samples.put("delta_accuracy", engine.accuracy().games());
        samples.put("delta_acpl", engine.acpl().games());
        samples.put("delta_blunders", engine.blunders().games());
        samples.put("delta_opening_accuracy", engine.openingAccuracy().games());
        samples.put("delta_middlegame_accuracy", engine.middlegameAccuracy().games());
        samples.put("delta_endgame_accuracy", engine.endgameAccuracy().games());
        samples.put("color_split", summary.games());
        samples.put("strength_split", summary.games());
        samples.put("delta_comeback", comeback.games());
        samples.put("delta_clock_end", clock.games());
        samples.put("after_loss_delta", afterLoss.games());

        return new ChessStatResult(summary, trend, form, engine, strength, colorSplit, comeback, clock, afterLoss,
                openings, withPicks, Collections.unmodifiableMap(samples));
    }

    private ChessAnalysisOutcome.Meta meta(String perf, int collected, List<GameRecord> records,
                                           Map<ExcludeReason, Integer> excluded, Instant collectedAt) {
        Map<String, Integer> byReason = new LinkedHashMap<>();
        for (ExcludeReason r : ExcludeReason.values()) {
            byReason.put(r.name(), excluded.getOrDefault(r, 0));
        }
        int analysed = (int) records.stream().filter(GameRecord::analysed).count();
        return new ChessAnalysisOutcome.Meta(perf, collected, records.size(), analysed,
                Collections.unmodifiableMap(byReason), collectedAt, highlightSettings.rangesVersion());
    }
}
