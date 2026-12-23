package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.PlayerAnalysis;
import com.finesse.chess.calc.domain.Results.EngineDeltas;
import com.finesse.chess.calc.domain.Results.EngineMetric;
import java.util.List;
import java.util.function.Function;

/**
 * 5.4 엔진 지표 Δ (분석된 게임만). 지표마다 양쪽 값이 다 있는 게임만 쓰고, 그 게임이 minGames판 미만이면 그 지표만 null.
 * 부호는 양수 = 본인 우위 — 정확도는 본인 − 상대, 손실·블런더는 상대 − 본인.
 */
public final class EngineDeltaCalculator {

    private EngineDeltaCalculator() {
    }

    public static EngineDeltas calculate(List<GameRecord> games, int minGames) {
        List<GameRecord> analysed = games.stream().filter(GameRecord::analysed).toList();
        return new EngineDeltas(analysed.size(),
                metric(analysed, PlayerAnalysis::accuracy, false, minGames),
                metric(analysed, PlayerAnalysis::acpl, true, minGames),
                metric(analysed, PlayerAnalysis::blunder, true, minGames),
                metric(analysed, PlayerAnalysis::openingAccuracy, false, minGames),
                metric(analysed, PlayerAnalysis::middlegameAccuracy, false, minGames),
                metric(analysed, PlayerAnalysis::endgameAccuracy, false, minGames));
    }

    /** @param lowerIsBetter true면 Δ = 상대 − 본인 */
    static EngineMetric metric(List<GameRecord> analysed, Function<PlayerAnalysis, Integer> f, boolean lowerIsBetter,
                               int minGames) {
        List<GameRecord> both = analysed.stream()
                .filter(g -> f.apply(g.myAnalysis()) != null && f.apply(g.oppAnalysis()) != null)
                .toList();
        if (both.size() < minGames) {
            return new EngineMetric(both.size(), null, null, null);
        }
        double mine = Stats.mean(both, g -> f.apply(g.myAnalysis()));
        double opp = Stats.mean(both, g -> f.apply(g.oppAnalysis()));
        return new EngineMetric(both.size(), mine, opp, lowerIsBetter ? opp - mine : mine - opp);
    }
}
