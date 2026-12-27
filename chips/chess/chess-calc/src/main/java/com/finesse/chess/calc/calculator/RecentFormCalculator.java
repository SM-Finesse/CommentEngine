package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.RecentForm;
import com.finesse.chess.calc.domain.Results.WindowDelta;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** 5.3 최근 폼과 구간 변화. games는 최신순 */
public final class RecentFormCalculator {

    static final int RECENT_GAMES = 40;

    private RecentFormCalculator() {
    }

    public static RecentForm calculate(List<GameRecord> games, double trendRatio) {
        List<GameRecord> recent = games.subList(0, Math.min(RECENT_GAMES, games.size()));
        List<String> results = recent.stream().map(g -> switch (g.result()) {
            case WIN -> "W";
            case DRAW -> "D";
            case LOSS -> "L";
        }).toList();
        double rate = Stats.scoreRate(recent);
        return new RecentForm(recent.size(), Stats.count(recent, GameRecord.Result.WIN),
                Stats.count(recent, GameRecord.Result.DRAW), Stats.count(recent, GameRecord.Result.LOSS),
                rate, results, rate - Stats.scoreRate(games), windowDelta(games, trendRatio));
    }

    /** 최근 N판 vs 나머지의 변화율(%) = (최근 평균 − 나머지 평균) ÷ |나머지 평균| × 100 */
    static WindowDelta windowDelta(List<GameRecord> games, double trendRatio) {
        int n = Math.min(games.size(), Stats.window(games.size(), trendRatio));
        List<GameRecord> recent = games.subList(0, n);
        List<GameRecord> rest = games.subList(n, games.size());
        return new WindowDelta(n,
                changePct(recent, rest, GameRecord::myRating),
                changePct(recent, rest, GameRecord::score),
                changePct(withAccuracy(recent), withAccuracy(rest), g -> g.myAnalysis().accuracy()),
                changePct(recent, rest, GameRecord::plies));
    }

    private static List<GameRecord> withAccuracy(List<GameRecord> games) {
        return games.stream().filter(g -> g.myAnalysis() != null && g.myAnalysis().accuracy() != null).toList();
    }

    private static Double changePct(List<GameRecord> recent, List<GameRecord> rest, ToDoubleFunction<GameRecord> f) {
        if (recent.isEmpty() || rest.isEmpty()) {
            return null;
        }
        double base = Stats.mean(rest, f);
        if (base == 0) {
            return null;
        }
        return (Stats.mean(recent, f) - base) / Math.abs(base) * 100;
    }
}
