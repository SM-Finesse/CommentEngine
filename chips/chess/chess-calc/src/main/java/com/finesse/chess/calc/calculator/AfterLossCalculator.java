package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.AfterLoss;
import java.util.ArrayList;
import java.util.List;

/**
 * 5.8 패배 직후. 세션 = 앞 게임 lastMoveAt과 다음 게임 createdAt의 간격이 gap 이하로 이어진 묶음.
 * after_loss_delta = 같은 세션에서 패배 바로 다음 게임들의 점수율 − 전체 점수율. 그 게임이 minGames판 미만이면 null.
 */
public final class AfterLossCalculator {

    private AfterLossCalculator() {
    }

    /** @param games 최신순 */
    public static AfterLoss calculate(List<GameRecord> games, int sessionGapMinutes, int minGames) {
        long gapMs = sessionGapMinutes * 60_000L;
        List<GameRecord> after = new ArrayList<>();
        // 오래된 순으로 본다: i+1이 i 바로 다음 게임
        for (int i = games.size() - 1; i > 0; i--) {
            GameRecord prev = games.get(i);
            GameRecord next = games.get(i - 1);
            boolean sameSession = next.playedAt() - prev.endedAt() <= gapMs;
            if (sameSession && prev.result() == GameRecord.Result.LOSS) {
                after.add(next);
            }
        }
        if (after.size() < minGames) {
            return new AfterLoss(after.size(), null, null);
        }
        double rate = Stats.scoreRate(after);
        return new AfterLoss(after.size(), rate, rate - Stats.scoreRate(games));
    }
}
