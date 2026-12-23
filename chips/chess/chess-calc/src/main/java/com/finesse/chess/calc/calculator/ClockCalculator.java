package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.ClockStats;
import java.util.List;

/**
 * 5.7 시간 관리 (시계 있는 게임만). 기준 시간 T = clock.totalTime(초), 남은 시간은 센티초 → 초.
 * <ul>
 *   <li>delta_clock_end = 평균((본인 마지막 남은 시간 − 상대 마지막 남은 시간) ÷ T)</li>
 *   <li>time_trouble_rate = 본인 남은 시간이 한 번이라도 T × ratio 미만인 게임 비율</li>
 *   <li>avg_move_time = 본인 수당 평균 사용 시간(초) = 직전 남은 시간 − 이번 남은 시간 + increment.
 *       각자 첫 수는 시계가 돌지 않아 빼고, 두 번째 수부터 센다</li>
 * </ul>
 * 시계 있는 게임이 minGames판 미만이면 세 값 모두 null.
 */
public final class ClockCalculator {

    private ClockCalculator() {
    }

    public static ClockStats calculate(List<GameRecord> games, double troubleRatio, int minGames) {
        List<GameRecord> clocked = games.stream()
                .filter(g -> g.clockTotal() != null && g.clockTotal() > 0
                        && !g.myClocks().isEmpty() && !g.oppClocks().isEmpty())
                .toList();
        if (clocked.size() < minGames) {
            return new ClockStats(clocked.size(), null, null, null);
        }
        double endSum = 0;
        int trouble = 0;
        double moveTimeSum = 0;
        int moves = 0;
        for (GameRecord g : clocked) {
            double t = g.clockTotal();
            List<Integer> mine = g.myClocks();
            List<Integer> opp = g.oppClocks();
            endSum += (mine.getLast() / 100.0 - opp.getLast() / 100.0) / t;
            if (mine.stream().anyMatch(c -> c / 100.0 < t * troubleRatio)) {
                trouble++;
            }
            int inc = g.clockIncrement() == null ? 0 : g.clockIncrement();
            for (int i = 1; i < mine.size(); i++) {
                moveTimeSum += (mine.get(i - 1) - mine.get(i)) / 100.0 + inc;
                moves++;
            }
        }
        return new ClockStats(clocked.size(), endSum / clocked.size(), (double) trouble / clocked.size(),
                moves == 0 ? null : moveTimeSum / moves);
    }
}
