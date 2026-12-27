package com.finesse.tetris.api;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * GET /api/v1/stats/{username} 응답.
 * 필드 구성은 Finesse-API명세서 4.1절 "응답 필드" 표를 그대로 따른다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StatsResponse(
        String username,
        @JsonProperty("cold_start") boolean coldStart,
        @JsonProperty("match_count") int matchCount,
        // TETR.IO에서 수집·계산한 시각 — 캐시 hit여도 이 값 그대로 ("N분 전 갱신" 표시용)
        @JsonProperty("updated_at") @JsonFormat(shape = JsonFormat.Shape.STRING) Instant updatedAt,
        Profile profile,
        @JsonProperty("fixed_metrics") FixedMetrics fixedMetrics,
        @JsonProperty("delta_metrics") DeltaMetrics deltaMetrics,
        @JsonProperty("round_curves") RoundCurves roundCurves,
        Rivals rivals,
        Map<String, Object> chapters, // 헤비 뷰 8챕터 차트 데이터 — 세부 스키마 [협의 필요], 확정 전까지 자유 구조
        @JsonProperty("highlight_judgement") HighlightJudgement highlightJudgement // 라이트 하이라이트 판정·선정(calc v4.3) — 콜드스타트면 null(생략)
        // 지표 신뢰도는 delta_metrics.reliability로 이동(프론트 요청 11/2) — 여기 top-level 필드는 두지 않는다.
) {

    /** highlight_judgement 없이 만드는 생성자 — 기존 테스트·콜드스타트용 */
    public StatsResponse(String username, boolean coldStart, int matchCount, Instant updatedAt, Profile profile,
                         FixedMetrics fixedMetrics, DeltaMetrics deltaMetrics, RoundCurves roundCurves,
                         Rivals rivals, Map<String, Object> chapters) {
        this(username, coldStart, matchCount, updatedAt, profile, fixedMetrics, deltaMetrics, roundCurves,
                rivals, chapters, null);
    }

    // avatarUrl·xp·country·joinedAt은 /users/{username} 호출이 실패했거나 값이 없는 계정이면 null(응답에서 생략).
    // avatarUrl은 검색한 본인 것만 — 상대(라이벌) 사진은 닉네임 마스킹 원칙(FR-09)에 어긋나 내려주지 않는다.
    // playTimeSeconds는 유저가 숨기면 -1 그대로 (프론트가 tr·glicko·rd처럼 음수를 숨김).
    // season*: 현재 시즌 TETRA LEAGUE 통산 판수·승·패·승률(0~1) — calc UserSummary.gamesPlayed·gamesWon·gamesLost (모듈 v4.1, 10/12).
    //   프로필 WIN RATE용(팀 결정: 시즌 통산 승률). fixed_metrics.win_rate·recent_form(분석한 최근 경기 기준)과 기준이 다르다.
    //   이번 시즌 판수가 0이면 4개 모두 null(생략).
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Profile(
            String rank,
            double tr,
            double glicko,
            double rd,
            Double apm,
            Double pps,
            Double vs,
            @JsonProperty("avatar_url") String avatarUrl,
            Double xp,
            String country,
            @JsonProperty("joined_at") @JsonFormat(shape = JsonFormat.Shape.STRING) Instant joinedAt,
            @JsonProperty("play_time_seconds") Double playTimeSeconds,
            @JsonProperty("friend_count") Integer friendCount,
            @JsonProperty("season_games_played") Integer seasonGamesPlayed,
            @JsonProperty("season_wins") Integer seasonWins,
            @JsonProperty("season_losses") Integer seasonLosses,
            @JsonProperty("season_win_rate") Double seasonWinRate,
            @JsonProperty("window_delta") WindowDelta windowDelta
    ) {
    }

    /**
     * 프로필 패널 5칸(TR·WR·APM·PPS·VS) 배지 — 최근 N판 vs 나머지 판의 변화율 %(9.4 = +9.4%) (calc ProfileWindowDeltaStats, 모듈 요청 10/8).
     * recentMatches = clamp(ceil(match_count × tr-trend-ratio), 3, 30). wrDeltaPct도 승률 차(%p)가 아니라 변화율(%)이다.
     * 비교할 나머지 판이 없거나 콜드스타트면 windowDelta 자체를 생략하고, trDeltaPct는 한쪽 구간에 TR이 없으면 단독 생략.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WindowDelta(
            @JsonProperty("recent_matches") int recentMatches,
            @JsonProperty("tr_delta_pct") Double trDeltaPct,
            @JsonProperty("wr_delta_pct") Double wrDeltaPct,
            @JsonProperty("apm_delta_pct") Double apmDeltaPct,
            @JsonProperty("pps_delta_pct") Double ppsDeltaPct,
            @JsonProperty("vs_delta_pct") Double vsDeltaPct
    ) {
    }

    // recentForm: 최근 최대 40경기 승패("W"/"L"), matches[0]이 최신이므로 index 0이 가장 최근 경기
    // winRate: 승패를 모르면 null(생략) — 0.0으로 보내면 "진짜 0%"와 "모름"이 구분되지 않는다(콜드스타트)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FixedMetrics(
            @JsonProperty("win_rate") Double winRate,
            @JsonProperty("tr_trend") List<Double> trTrend,
            @JsonProperty("recent_form") List<String> recentForm
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeltaMetrics(
            @JsonProperty("tr_trend_delta") Double trTrendDelta,
            @JsonProperty("tr_trend_basis") TrTrendBasis trTrendBasis, // tr_trend_delta의 근거 값 — TR이 있는 경기가 없으면 null
            @JsonProperty("playstyle_relative") PlaystyleRelative playstyleRelative,
            Attack attack,
            Defense defense,
            @JsonProperty("strength_split") Double strengthSplit, // 매치 당시 TR이 있는 매치가 5판 미만이면 null (필드 자체 제외에 해당)
            @JsonProperty("strength_quintiles") List<StrengthQuintile> strengthQuintiles, // strength_split의 분위별 승률 Q1 → Q5, strength_split이 없으면 null
            @JsonProperty("comeback_rate") Double comebackRate,
            @JsonProperty("comeback_rate_against") Double comebackRateAgainst, // 2판 이상 앞서다 역전당한 비율 (API 명세서 4.1 표)
            // comeback_rate − comeback_rate_against (calc HighlightStats) — 라이트 하이라이트 후보 키.
            // 프론트가 LLM이 고른 stat의 근거 값을 delta_metrics에서 찾으므로 여기에도 둔다. 둘 중 하나라도 없으면 null
            @JsonProperty("delta_comeback") Double deltaComeback,
            @JsonProperty("comeback_samples") ComebackSamples comebackSamples,
            @JsonProperty("session_vs_slope") Double sessionVsSlope,
            // 하이라이트 후보 11개의 신뢰도(calc ReliabilityReport) — 지표 키 → 라벨. 값이 null인 지표는 키가 없다.
            // 화면(헤비뷰 근거 칩) 표시 전용 — LLM 요청에는 넣지 않는다(프론트 요청 11/2). 판정이 없으면 null(생략)
            Map<String, MetricReliability> reliability
    ) {
        /** reliability 없이 만드는 생성자 — 기존 테스트용 */
        public DeltaMetrics(Double trTrendDelta, TrTrendBasis trTrendBasis, PlaystyleRelative playstyleRelative,
                            Attack attack, Defense defense, Double strengthSplit,
                            List<StrengthQuintile> strengthQuintiles, Double comebackRate, Double comebackRateAgainst,
                            Double deltaComeback, ComebackSamples comebackSamples, Double sessionVsSlope) {
            this(trTrendDelta, trTrendBasis, playstyleRelative, attack, defense, strengthSplit, strengthQuintiles,
                    comebackRate, comebackRateAgainst, deltaComeback, comebackSamples, sessionVsSlope, null);
        }
    }

    /**
     * 지표 하나의 신뢰도 라벨 (calc MetricReliability, 「지표 신뢰도 판정 기준」). null인 필드는 생략한다.
     * metricLevel: 지표 단위 표시 — "caution"(R₃₀₀ < 0.9, 해석 주의)·"unreliable"(R₃₀₀ < 0.5, 신뢰 불가), 표시 없음이면 null.
     *   Δ 8종은 넣지 않는다(프론트 요청 11/2).
     * lowSample·suspicious: 유저 단위 "표본 부족"·"의심 데이터 포함" — true일 때만 넣고 false는 null.
     *   delta_comeback은 유저 단위 판정을 하지 않아 metricLevel만 넣는다.
     * referenceSampleOnly: 표본 부족 근거가 2단계 기준 표본 미달(BELOW_REFERENCE_SAMPLE) 하나뿐이면 true (C6 moderate).
     *   lowSample이 true일 때만 넣고, 아니면 null.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MetricReliability(
            @JsonProperty("metric_level") String metricLevel,
            @JsonProperty("low_sample") Boolean lowSample,
            Boolean suspicious,
            @JsonProperty("reference_sample_only") Boolean referenceSampleOnly
    ) {
    }

    /**
     * TR 추이 카드·heavy 01장의 근거 값 — calc tr_trend_delta와 같은 N으로 계산 (모듈 요청 10/7).
     * recentMatches = clamp(ceil(totalMatches × tr-trend-ratio), 3, 30)이고 totalMatches보다 클 수 없다.
     * totalMatches는 매치 당시 TR이 있는 경기 수(= fixed_metrics.tr_trend 길이)라 match_count와 다를 수 있다.
     * recentAvgTr − overallAvgTr = tr_trend_delta.
     */
    public record TrTrendBasis(
            @JsonProperty("recent_matches") int recentMatches,
            @JsonProperty("total_matches") int totalMatches,
            @JsonProperty("recent_avg_tr") double recentAvgTr,
            @JsonProperty("overall_avg_tr") double overallAvgTr
    ) {
    }

    /**
     * heavy "상대 강도별 승률" 차트의 막대 하나 (calc HighlightStats.StrengthQuintile, 모듈 요청 10/8).
     * quintile 1 = 가장 약한 상대 구간, 5 = 가장 강한 상대 구간. winRate = wins ÷ matches (0~1).
     */
    public record StrengthQuintile(
            int quintile,
            int matches,
            int wins,
            @JsonProperty("win_rate") double winRate
    ) {
    }

    /**
     * 역전 지표의 표본 수 — heavy 06장 "몇 번 중 몇 번" 표시와 LLM 역전 챕터 입력용 (calc HighlightStats).
     * comebackRate = comebackWon ÷ comebackOpportunities, comebackRateAgainst = comebackAgainstAllowed ÷ comebackAgainstOpportunities.
     */
    public record ComebackSamples(
            @JsonProperty("comeback_opportunities") int comebackOpportunities,
            @JsonProperty("comeback_won") int comebackWon,
            @JsonProperty("comeback_against_opportunities") int comebackAgainstOpportunities,
            @JsonProperty("comeback_against_allowed") int comebackAgainstAllowed
    ) {
    }

    // 계산 가능한 매치 비율이 낮으면 calc가 4개 모두 null로 준다 (LLM/AI 파트 설계 v1.2 5.1절)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlaystyleRelative(
            @JsonProperty("delta_opener") Double deltaOpener,
            @JsonProperty("delta_plonk") Double deltaPlonk,
            @JsonProperty("delta_stride") Double deltaStride,
            @JsonProperty("delta_inf_ds") Double deltaInfDs
    ) {
    }

    /**
     * 03장 공격 효율. myAvg·oppAvg는 heavy "나 vs 상대 평균" 막대용으로, Δ와 같은 매치 집합의 평균이라
     * myAvg − oppAvg = Δ다 (calc DeltaStats.mine·opp, 모듈 요청 10/8). LLM 입력에는 넣지 않는다(withoutAverages).
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Attack(
            @JsonProperty("delta_app") double deltaApp,
            @JsonProperty("delta_weighted_app") double deltaWeightedApp,
            @JsonProperty("my_avg") AttackAvg myAvg,
            @JsonProperty("opp_avg") AttackAvg oppAvg
    ) {
        public Attack(double deltaApp, double deltaWeightedApp) {
            this(deltaApp, deltaWeightedApp, null, null);
        }

        /** LLM/AI 파트 설계 v1.2 스키마 그대로 — Δ 두 개만 */
        public Attack withoutAverages() {
            return new Attack(deltaApp, deltaWeightedApp);
        }
    }

    public record AttackAvg(
            double app,
            @JsonProperty("weighted_app") double weightedApp
    ) {
    }

    /** 04장 수비·가비지. myAvg·oppAvg는 Attack과 같은 규칙 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Defense(
            @JsonProperty("delta_vs_apm") double deltaVsApm,
            @JsonProperty("delta_cheese_index") double deltaCheeseIndex,
            @JsonProperty("my_avg") DefenseAvg myAvg,
            @JsonProperty("opp_avg") DefenseAvg oppAvg
    ) {
        public Defense(double deltaVsApm, double deltaCheeseIndex) {
            this(deltaVsApm, deltaCheeseIndex, null, null);
        }

        /** LLM/AI 파트 설계 v1.2 스키마 그대로 — Δ 두 개만 */
        public Defense withoutAverages() {
            return new Defense(deltaVsApm, deltaCheeseIndex);
        }
    }

    public record DefenseAvg(
            @JsonProperty("vs_apm") double vsApm,
            @JsonProperty("cheese_index") double cheeseIndex
    ) {
    }

    // samples: 그 라운드 순서의 라운드 수 — vs와 같은 길이, 값이 작을수록 평균이 흔들린다 (calc RoundPoint.samples)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RoundCurves(List<Double> pps, List<Double> vs, List<Integer> samples) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Rivals(
            List<RivalItem> items,
            int page,
            @JsonProperty("page_size") int pageSize,
            int total
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RivalItem(
            @JsonProperty("nickname_masked") String nicknameMasked,
            int matches,
            int wins,
            int losses,
            @JsonProperty("last_match_at") @JsonFormat(shape = JsonFormat.Shape.STRING) Instant lastMatchAt
    ) {
    }

    /**
     * 라이트 하이라이트 판정·선정 결과 (calc HighlightJudgement, 설계서 30장 v4.3 — 10/16 결정: 판정·선정은 calc, LLM은 코멘트만).
     * rangesVersion: 판정에 쓴 보통 범위 버전(예: ref-2026-10-15-g2). rangeGroup: 티어 묶음 t1~t5 또는 default(Z·등급 없음).
     * metrics: 후보 11개 판정(고정 순서). picks: 선정 0~3개(pick1 → pick3) — 범위 밖 지표가 모자라면 '보통'(normal)으로 채운 지표도 들어온다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HighlightJudgement(
            @JsonProperty("ranges_version") String rangesVersion,
            @JsonProperty("range_group") String rangeGroup,
            List<JudgedMetric> metrics,
            List<JudgedMetric> picks
    ) {
    }

    /**
     * 지표 하나의 판정. zone: high·normal·low·none. deviation: 벗어난 정도(소수 둘째 자리, 범위 밖 최소 ±0.01) — normal은 0.0, none은 생략.
     * edgeGap: normal일 때만 가까운 경계까지 거리 ÷ 범위 폭. value는 판정에 쓴 값이다 — delta_comeback은 표본 수로 평균 쪽에 당긴
     * 축소값(k=20)이라 delta_metrics.delta_comeback(원값)과 다르다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record JudgedMetric(
            String key,
            String group,
            Double value,
            double q1,
            double q3,
            String zone,
            Double deviation,
            @JsonProperty("edge_gap") Double edgeGap
    ) {
    }

}
