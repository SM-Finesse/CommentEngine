package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.Comeback;
import java.util.List;

/**
 * 5.6 역전 (분석 게임만). startPly 뒤(ply 번호 > startPly)의 본인 기준 평가만 본다.
 * <ul>
 *   <li>역전 기회: 평가 ≤ −evalCp인 수가 있음 → 이기면 역전 성공, 비기면 comeback_draws</li>
 *   <li>역전 허용 기회: 평가 ≥ +evalCp인 수가 있음 → 지면 역전당함</li>
 * </ul>
 * delta_comeback = 역전 성공률 − 역전당함 비율. 기회가 0이면 그 비율 null, 하나라도 null이면 delta null.
 */
public final class ComebackCalculator {

    private ComebackCalculator() {
    }

    public static Comeback calculate(List<GameRecord> games, int evalCp, int startPly) {
        int withEvals = 0;
        int opportunities = 0;
        int won = 0;
        int draws = 0;
        int againstOpportunities = 0;
        int againstLost = 0;
        for (GameRecord g : games) {
            if (g.myEvals() == null) {
                continue;
            }
            withEvals++;
            boolean behind = false;
            boolean ahead = false;
            // myEvals[i] = (i + 1)번째 ply 뒤의 평가
            for (int i = startPly; i < g.myEvals().size(); i++) {
                Integer cp = g.myEvals().get(i);
                if (cp == null) {
                    continue;
                }
                behind |= cp <= -evalCp;
                ahead |= cp >= evalCp;
            }
            if (behind) {
                opportunities++;
                if (g.result() == GameRecord.Result.WIN) {
                    won++;
                } else if (g.result() == GameRecord.Result.DRAW) {
                    draws++;
                }
            }
            if (ahead) {
                againstOpportunities++;
                if (g.result() == GameRecord.Result.LOSS) {
                    againstLost++;
                }
            }
        }
        Double rate = opportunities == 0 ? null : (double) won / opportunities;
        Double against = againstOpportunities == 0 ? null : (double) againstLost / againstOpportunities;
        Double delta = rate == null || against == null ? null : rate - against;
        return new Comeback(withEvals, opportunities, won, draws, againstOpportunities, againstLost, rate, against, delta);
    }
}
