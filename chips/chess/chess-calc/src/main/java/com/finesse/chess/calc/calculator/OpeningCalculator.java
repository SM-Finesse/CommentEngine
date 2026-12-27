package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.OpeningStat;
import com.finesse.chess.calc.domain.Results.Openings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 5.9 오프닝. 색별로 많이 둔 계열(이름의 ":" 앞) 상위 3개 — 판수, 점수율, 대표 ECO(가장 많이 나온 것, 같으면 사전순 앞).
 * 3판 미만 계열은 뺀다. 순서는 판수 내림차순, 같으면 계열 이름 오름차순. 하이라이트 후보가 아니다.
 */
public final class OpeningCalculator {

    static final int TOP = 3;
    static final int MIN_GAMES = 3;

    private OpeningCalculator() {
    }

    public static Openings calculate(List<GameRecord> games) {
        return new Openings(top(games, GameRecord.Color.WHITE), top(games, GameRecord.Color.BLACK));
    }

    private static List<OpeningStat> top(List<GameRecord> games, GameRecord.Color color) {
        Map<String, List<GameRecord>> byFamily = new LinkedHashMap<>();
        for (GameRecord g : games) {
            if (g.color() == color && g.openingFamily() != null) {
                byFamily.computeIfAbsent(g.openingFamily(), k -> new ArrayList<>()).add(g);
            }
        }
        return byFamily.entrySet().stream()
                .filter(e -> e.getValue().size() >= MIN_GAMES)
                .map(e -> new OpeningStat(e.getKey(), e.getValue().size(), Stats.scoreRate(e.getValue()),
                        eco(e.getValue())))
                .sorted(Comparator.comparingInt(OpeningStat::games).reversed().thenComparing(OpeningStat::family))
                .limit(TOP)
                .toList();
    }

    private static String eco(List<GameRecord> games) {
        Map<String, Integer> counts = new TreeMap<>();
        for (GameRecord g : games) {
            if (g.openingEco() != null) {
                counts.merge(g.openingEco(), 1, Integer::sum);
            }
        }
        String best = null;
        int max = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) { // TreeMap: 같은 수면 사전순 앞이 먼저
            if (e.getValue() > max) {
                best = e.getKey();
                max = e.getValue();
            }
        }
        return best;
    }
}
