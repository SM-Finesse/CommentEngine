package com.finesse.chess.calc.domain;

import java.util.List;

/**
 * 지표 계산 결과 레코드 모음 (설계서 5장). 모든 Δ는 양수 = 본인 우위, 점수율은 0 ~ 1 비율.
 * 값을 낼 수 없으면 null (각 절의 null 조건).
 */
public final class Results {

    private Results() {
    }

    /** 5.1 결과 요약 */
    public record ResultSummary(int games, int wins, int draws, int losses, double scoreRate,
                                int whiteGames, int blackGames, Double whiteScoreRate, Double blackScoreRate,
                                Double flagLossRate) {
    }

    /** 5.2 레이팅 추이. series는 오래된 순 (playedAt, 게임 후 레이팅) */
    public record RatingTrend(int window, double ratingTrendDelta, List<RatingPoint> series, Integer currentRating) {
    }

    public record RatingPoint(long playedAt, int rating) {
    }

    /**
     * 5.3 최근 폼. results는 최신순 W·D·L, scoreRateChange = 최근 점수율 − 전체 점수율
     */
    public record RecentForm(int games, int wins, int draws, int losses, double scoreRate, List<String> results,
                             double scoreRateChange, WindowDelta profileWindowDelta) {
    }

    /** 5.3 최근 N판 vs 나머지의 변화율(%). 나머지가 없거나 0이면 null */
    public record WindowDelta(int window, Double ratingChangePct, Double scoreRateChangePct,
                              Double accuracyChangePct, Double avgPliesChangePct) {
    }

    /** 5.4 엔진 지표 하나 — games: 양쪽 값이 있는 게임 수, mine − opp = delta (부호는 지표마다 본인 우위로) */
    public record EngineMetric(int games, Double mine, Double opp, Double delta) {
    }

    /** 5.4 엔진 지표 Δ */
    public record EngineDeltas(int analysedGames, EngineMetric accuracy, EngineMetric acpl, EngineMetric blunders,
                               EngineMetric openingAccuracy, EngineMetric middlegameAccuracy,
                               EngineMetric endgameAccuracy) {
    }

    /** 5.5 분위 하나 — Q1 = 가장 약한 상대 구간, Q5 = 가장 강한 상대 구간 */
    public record Quintile(int index, int games, int wins, int draws, int losses, Double scoreRate) {
    }

    public record StrengthSplit(Double strengthSplit, List<Quintile> quintiles) {
    }

    /** 5.6 역전 (분석 게임만). opportunities = 역전 기회, against* = 역전 허용 기회 */
    public record Comeback(int games, int opportunities, int won, int draws, int againstOpportunities,
                           int againstLost, Double comebackRate, Double comebackRateAgainst, Double deltaComeback) {
    }

    /** 5.7 시간 관리 (시계 있는 게임만) */
    public record ClockStats(int games, Double deltaClockEnd, Double timeTroubleRate, Double avgMoveTime) {
    }

    /** 5.8 패배 직후 — games: 같은 세션에서 패배 바로 다음 게임 수 */
    public record AfterLoss(int games, Double scoreRate, Double afterLossDelta) {
    }

    /** 5.9 오프닝 계열 하나 */
    public record OpeningStat(String family, int games, double scoreRate, String eco) {
    }

    public record Openings(List<OpeningStat> white, List<OpeningStat> black) {
    }
}
