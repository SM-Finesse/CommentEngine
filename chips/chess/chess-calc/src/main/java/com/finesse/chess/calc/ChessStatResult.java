package com.finesse.chess.calc;

import com.finesse.chess.calc.domain.Results;
import com.finesse.chess.calc.highlight.HighlightJudgement;
import java.util.Map;

/**
 * 지표 계산 결과 (설계서 7장 ChessStatResult).
 *
 * @param colorSplit  백 점수율 − 흑 점수율 (한쪽 색이 3판 미만이면 null, 설계서 6.1절 7번)
 * @param sampleGames 하이라이트 후보마다 그 값을 내는 데 쓴 게임 수 (신뢰도 판정용, 설계서에 없음)
 */
public record ChessStatResult(
        Results.ResultSummary resultSummary,
        Results.RatingTrend ratingTrend,
        Results.RecentForm recentForm,
        Results.EngineDeltas engine,
        Results.StrengthSplit strength,
        Double colorSplit,
        Results.Comeback comeback,
        Results.ClockStats clock,
        Results.AfterLoss afterLoss,
        Results.Openings openings,
        HighlightJudgement highlightJudgement,
        Map<String, Integer> sampleGames) {
}
