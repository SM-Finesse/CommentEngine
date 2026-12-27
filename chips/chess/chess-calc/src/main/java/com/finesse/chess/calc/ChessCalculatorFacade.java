package com.finesse.chess.calc;

import com.finesse.chess.calc.collector.LichessClient;
import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.collector.LichessUser;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 공개 진입점 (설계서 7장): 수집 → 정제 → 계산 → Cold Start 분기.
 * 없는 유저·정지 계정·요청 제한·lichess 장애는 {@link com.finesse.chess.calc.collector.LichessException}으로 나간다.
 */
public final class ChessCalculatorFacade {

    /** 주력 시간 규칙 후보 — 같은 판수면 앞쪽 */
    public static final List<String> SPEEDS = List.of("bullet", "blitz", "rapid", "classical");

    private final LichessClient client;
    private final ChessStatsCalculator calculator;
    private final Clock clock;

    public ChessCalculatorFacade(LichessClient client, ChessStatsCalculator calculator, Clock clock) {
        this.client = client;
        this.calculator = calculator;
        this.clock = clock;
    }

    /**
     * @param perf 시간 규칙. null이면 누적 판수가 가장 많은 것 (설계서 A3은 「1년 안에 가장 많이 둔 것」이지만,
     *             그러려면 게임을 시간 규칙마다 받아야 해서 호출 1의 누적 판수로 고른다)
     */
    public ChessAnalysisOutcome analyze(String username, String perf) {
        LichessUser user = client.fetchUser(username);
        String chosen = perf != null ? perf : mainPerf(user);
        Instant now = clock.instant();
        ChessCalcSettings s = calculator.settings();
        if (chosen == null || user.games(chosen) < s.coldStartThreshold()) {
            return calculator.calculate(user, List.of(), username, chosen, now);
        }
        long since = now.minus(s.windowDays(), ChronoUnit.DAYS).toEpochMilli();
        List<LichessGame> games = client.fetchGames(username, chosen, since, s.maxGames());
        return calculator.calculate(user, games, username, chosen, clock.instant());
    }

    /** bullet·blitz·rapid·classical 중 누적 판수가 가장 많은 것. 모두 0판이면 null */
    public static String mainPerf(LichessUser user) {
        String best = null;
        int max = 0;
        for (String s : SPEEDS) {
            if (user.games(s) > max) {
                best = s;
                max = user.games(s);
            }
        }
        return best;
    }
}
