package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** 계산기들이 같이 쓰는 평균·점수율 */
final class Stats {

    private Stats() {
    }

    static double scoreRate(List<GameRecord> games) {
        return mean(games, GameRecord::score);
    }

    static <T> double mean(List<T> xs, ToDoubleFunction<T> f) {
        double sum = 0;
        for (T x : xs) {
            sum += f.applyAsDouble(x);
        }
        return sum / xs.size();
    }

    static int count(List<GameRecord> games, GameRecord.Result r) {
        int n = 0;
        for (GameRecord g : games) {
            if (g.result() == r) {
                n++;
            }
        }
        return n;
    }

    /** 최근 N판 = clamp(ceil(판수 × ratio), 3, 30) — TETR.IO tr_trend_delta와 같은 N (설계서 5.2절) */
    static int window(int games, double ratio) {
        return Math.min(30, Math.max(3, (int) Math.ceil(games * ratio)));
    }
}
