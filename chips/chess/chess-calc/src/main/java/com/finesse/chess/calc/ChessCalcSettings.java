package com.finesse.chess.calc;

/**
 * 지표 계산 설정 (설계서 8장). null이면 설계서 기본값.
 *
 * @param maxGames              한 번에 받는 최대 판수 (10 이상)
 * @param windowDays            최근 며칠의 게임만 받을지 (1 이상)
 * @param coldStartThreshold    이보다 적으면 분석하지 않음
 * @param minAnalysedGames      엔진 지표·국면·시간·패배 직후 등 지표 하나를 내는 최소 판수
 * @param comebackEvalCp        역전 기회로 보는 불리함(센티폰, 0 초과)
 * @param comebackStartPly      이 ply 뒤부터 평가값을 본다 (0 이상)
 * @param sessionGapMinutes     세션을 나누는 간격(분)
 * @param timeTroubleRatio      시간 부족으로 보는 남은 시간 비율 (0 ~ 1)
 * @param trendRatio            최근 N판 = clamp(ceil(판수 × 이 값), 3, 30) (0.1 ~ 0.5)
 * @param reliableSampleGames   지표에 쓴 판수가 이보다 적으면 신뢰도 insufficient (설계서에 없음 — 칩 계약용, 제안값)
 */
public record ChessCalcSettings(
        Integer maxGames,
        Integer windowDays,
        Integer coldStartThreshold,
        Integer minAnalysedGames,
        Integer comebackEvalCp,
        Integer comebackStartPly,
        Integer sessionGapMinutes,
        Double timeTroubleRatio,
        Double trendRatio,
        Integer reliableSampleGames) {

    public ChessCalcSettings {
        maxGames = orDefault(maxGames, 300);
        windowDays = orDefault(windowDays, 365);
        coldStartThreshold = orDefault(coldStartThreshold, 10);
        minAnalysedGames = orDefault(minAnalysedGames, 5);
        comebackEvalCp = orDefault(comebackEvalCp, 200);
        comebackStartPly = orDefault(comebackStartPly, 10);
        sessionGapMinutes = orDefault(sessionGapMinutes, 30);
        timeTroubleRatio = timeTroubleRatio == null ? 0.1 : timeTroubleRatio;
        trendRatio = trendRatio == null ? 0.3 : trendRatio;
        reliableSampleGames = orDefault(reliableSampleGames, 20);
        check(maxGames >= 10, "max-games는 10 이상: " + maxGames);
        check(windowDays >= 1, "window-days는 1 이상: " + windowDays);
        check(comebackEvalCp > 0, "comeback-eval-cp는 0 초과: " + comebackEvalCp);
        check(comebackStartPly >= 0, "comeback-start-ply는 0 이상: " + comebackStartPly);
        check(timeTroubleRatio >= 0 && timeTroubleRatio <= 1, "time-trouble-ratio는 0 ~ 1: " + timeTroubleRatio);
        check(trendRatio >= 0.1 && trendRatio <= 0.5, "trend-ratio는 0.1 ~ 0.5: " + trendRatio);
    }

    /** 모두 설계서 기본값 */
    public static ChessCalcSettings defaults() {
        return new ChessCalcSettings(null, null, null, null, null, null, null, null, null, null);
    }

    private static Integer orDefault(Integer v, int d) {
        return v == null ? d : v;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}
