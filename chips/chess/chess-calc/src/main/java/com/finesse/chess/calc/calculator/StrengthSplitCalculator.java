package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.Quintile;
import com.finesse.chess.calc.domain.Results.StrengthSplit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 5.5 상대 강도별 점수율 (TETR.IO 11.2절과 같음).
 * 레이팅 차(본인 − 상대) 내림차순 → 5분위(나머지는 Q5부터 한 판씩) → strength_split = Q5 점수율 − Q1 점수율.
 * 앞쪽(Q1)이 가장 약한 상대. 동률은 playedAt 내림차순, gameId 오름차순. 5판 미만이면 null.
 */
public final class StrengthSplitCalculator {

    static final int BUCKETS = 5;

    private StrengthSplitCalculator() {
    }

    public static StrengthSplit calculate(List<GameRecord> games) {
        if (games.size() < BUCKETS) {
            return new StrengthSplit(null, List.of());
        }
        List<GameRecord> sorted = games.stream()
                .sorted(Comparator.comparingInt((GameRecord g) -> g.myRating() - g.oppRating()).reversed()
                        .thenComparing(Comparator.comparingLong(GameRecord::playedAt).reversed())
                        .thenComparing(GameRecord::gameId))
                .toList();
        int base = sorted.size() / BUCKETS;
        int rem = sorted.size() % BUCKETS;
        List<Quintile> out = new ArrayList<>(BUCKETS);
        int from = 0;
        for (int q = 1; q <= BUCKETS; q++) {
            int size = base + (q > BUCKETS - rem ? 1 : 0);
            List<GameRecord> part = sorted.subList(from, from + size);
            from += size;
            out.add(new Quintile(q, part.size(), Stats.count(part, GameRecord.Result.WIN),
                    Stats.count(part, GameRecord.Result.DRAW), Stats.count(part, GameRecord.Result.LOSS),
                    part.isEmpty() ? null : Stats.scoreRate(part)));
        }
        return new StrengthSplit(out.get(BUCKETS - 1).scoreRate() - out.get(0).scoreRate(), List.copyOf(out));
    }
}
