package com.finesse.chess.calc;

import com.finesse.chess.calc.domain.Results;
import java.time.Instant;
import java.util.Map;

/**
 * 분석 결과 (설계서 7장). 없는 유저·정지 계정·lichess 장애는 결과가 아니라
 * {@link com.finesse.chess.calc.collector.LichessException}으로 나간다.
 */
public sealed interface ChessAnalysisOutcome {

    Meta meta();

    /**
     * @param perf             분석한 시간 규칙 (판수가 없으면 null)
     * @param collectedGames   받은 게임 수
     * @param usableGames      정제 뒤 남은 게임 수
     * @param analysedGames    본인·상대 엔진 분석이 모두 있는 게임 수
     * @param excludedByReason 정제에서 뺀 사유별 수 (ExcludeReason 순서)
     * @param rangesVersion    하이라이트 보통 범위 버전
     */
    record Meta(String perf, int collectedGames, int usableGames, int analysedGames,
                Map<String, Integer> excludedByReason, Instant collectedAt, String rangesVersion) {
    }

    record Analyzed(Meta meta, ChessStatResult result) implements ChessAnalysisOutcome {
    }

    /**
     * 정제 후 10판 미만 (설계서 A4 — 3단계).
     *
     * @param stage      ACCUMULATED(시간 규칙 누적 판수) · WINDOW(기간 안에 받은 판수) · CLEANED(정제 후)
     * @param recentForm 남은 게임이 있으면 최근 폼, 없으면 null
     */
    record ColdStart(Meta meta, String stage, Results.RecentForm recentForm) implements ChessAnalysisOutcome {
    }
}
