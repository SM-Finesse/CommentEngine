package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.RatingPoint;
import com.finesse.chess.calc.domain.Results.RatingTrend;
import java.util.ArrayList;
import java.util.List;

/** 5.2 레이팅 추이. games는 최신순 */
public final class RatingTrendCalculator {

    private RatingTrendCalculator() {
    }

    /** @param currentRating 호출 1의 perfs.{perf}.rating (참고용, 없으면 null) */
    public static RatingTrend calculate(List<GameRecord> games, double trendRatio, Integer currentRating) {
        int n = Math.min(games.size(), Stats.window(games.size(), trendRatio));
        double recent = Stats.mean(games.subList(0, n), GameRecord::myRating);
        double all = Stats.mean(games, GameRecord::myRating);
        List<RatingPoint> series = new ArrayList<>(games.size());
        for (int i = games.size() - 1; i >= 0; i--) {
            GameRecord g = games.get(i);
            series.add(new RatingPoint(g.playedAt(), g.ratingAfter()));
        }
        return new RatingTrend(n, recent - all, List.copyOf(series), currentRating);
    }
}
