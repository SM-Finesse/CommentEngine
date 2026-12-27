package com.finesse.chess.api;

import com.commentengine.api.Degree;
import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.LightRequest;
import com.finesse.chess.calc.ChessStatResult;
import com.finesse.chess.calc.highlight.HighlightZone;
import com.finesse.chess.calc.highlight.JudgedMetric;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 고른 지표 → 엔진 요청 (테트리스 칩 LightItems·LightCommentTemplates·LightRequestBuilder 자리).
 * 엔진은 분야를 모르므로 칩이 항목마다 이름·뜻·값 표기·방향 문장·강도·신뢰도·규칙·금지 낱말을 다 채워 보낸다.
 * 유저명·상대 가명 같은 식별자는 넣지 않는다.
 * <p>
 * 무작위로 고르는 부분이 없다 — 같은 통계면 언제나 같은 요청이 나간다 (측정 때 시드를 고정할 것이 없음).
 */
public final class ChessLightItems {

    /** 하이라이트 최대 개수 */
    public static final int MAX = 3;

    static final String SUFFICIENT = "sufficient";
    static final String INSUFFICIENT = "insufficient";

    static final EngineContext CONTEXT = new EngineContext("체스 전적 하이라이트", List.of(
            "다른 유저와 비교하지 마세요('다른 유저', '평균적인 플레이어', '상위 몇 %').",
            "입력에 없는 숫자나 사실은 쓰지 마세요.",
            "공격적, 수비적 같은 플레이스타일은 쓰지 마세요.",
            "연승, 연패, 티어는 쓰지 마세요."));

    static final List<String> COMMON_MUST_NOT =
            List.of("다른 유저", "다른 플레이어", "평균적인 플레이어", "상위", "연승", "연패", "티어", "공격적", "수비적");

    /**
     * 고른 지표 하나
     *
     * @param key     후보 키
     * @param value   화면에 보이는 원값 (delta_comeback은 축소값이 아니라 원값)
     * @param zone    high·normal·low
     * @param samples 그 값을 내는 데 쓴 게임 수
     */
    public record Pick(String key, double value, String zone, int samples) {
    }

    /** 지표 하나의 이름·뜻·묶음 */
    record Metric(String label, String meaning, Kind kind) {
    }

    /** 방향 문장 묶음 — RANK는 '앞섭니다/밀립니다', 그 밖은 지표마다 비교 기준이 다르다 */
    enum Kind { RANK, COLOR, STRENGTH, COMEBACK, AFTER_LOSS }

    static final Map<String, Metric> METRICS = Map.ofEntries(
            Map.entry("delta_accuracy", new Metric("정확도",
                    "엔진 분석 게임에서 본인 정확도에서 상대 정확도를 뺀 평균. 양수면 본인이 더 정확하게 둠", Kind.RANK)),
            Map.entry("delta_acpl", new Metric("수당 평균 손실",
                    "엔진 분석 게임에서 한 수당 평균 손실을 상대와 견준 값. 양수면 본인 손실이 더 작음", Kind.RANK)),
            Map.entry("delta_blunders", new Metric("큰 실수 빈도",
                    "엔진 분석 게임에서 한 판당 큰 실수 수를 상대와 견준 값. 양수면 본인 큰 실수가 더 적음", Kind.RANK)),
            Map.entry("delta_opening_accuracy", new Metric("오프닝 정확도",
                    "오프닝 국면의 본인 정확도에서 상대 정확도를 뺀 평균. 양수면 본인이 더 정확", Kind.RANK)),
            Map.entry("delta_middlegame_accuracy", new Metric("미들게임 정확도",
                    "미들게임 국면의 본인 정확도에서 상대 정확도를 뺀 평균. 양수면 본인이 더 정확", Kind.RANK)),
            Map.entry("delta_endgame_accuracy", new Metric("엔드게임 정확도",
                    "엔드게임 국면의 본인 정확도에서 상대 정확도를 뺀 평균. 양수면 본인이 더 정확", Kind.RANK)),
            Map.entry("delta_clock_end", new Metric("끝날 때 남은 시간",
                    "게임이 끝날 때 남은 시간을 기준 시간 대비로 상대와 견준 평균. 양수면 본인 시간이 더 많이 남음", Kind.RANK)),
            Map.entry("color_split", new Metric("백과 흑의 점수율 차이",
                    "백으로 둔 게임의 점수율에서 흑으로 둔 게임의 점수율을 뺀 값. 양수면 백일 때 점수율이 높음", Kind.COLOR)),
            Map.entry("strength_split", new Metric("상대 강도별 점수율",
                    "가장 강한 상대 구간의 점수율에서 가장 약한 상대 구간의 점수율을 뺀 값. 음수면 강한 상대에게 점수율이 떨어짐",
                    Kind.STRENGTH)),
            Map.entry("delta_comeback", new Metric("역전 경향",
                    "불리하던 게임을 이긴 비율에서 유리하던 게임을 진 비율을 뺀 값. 양수면 역전승 경향이 강함", Kind.COMEBACK)),
            Map.entry("after_loss_delta", new Metric("패배 직후 점수율",
                    "같은 자리에서 진 바로 다음 게임들의 점수율에서 전체 점수율을 뺀 값. 양수면 진 뒤에 바로 만회함",
                    Kind.AFTER_LOSS)));

    private ChessLightItems() {
    }

    /** highlight_judgement.picks 순서대로 — 영역이 high·normal·low가 아니거나 원값이 없으면 뺀다. 최대 3개 */
    public static List<Pick> picks(ChessStatResult r) {
        List<Pick> out = new ArrayList<>();
        for (JudgedMetric m : r.highlightJudgement().picks()) {
            if (out.size() == MAX) {
                break;
            }
            if (m.zone() == HighlightZone.NONE || !METRICS.containsKey(m.key())) {
                continue;
            }
            Double v = displayValue(r, m.key());
            if (v == null || !Double.isFinite(v)) {
                continue;
            }
            out.add(new Pick(m.key(), v, m.zone().wireName(), r.sampleGames().getOrDefault(m.key(), 0)));
        }
        return List.copyOf(out);
    }

    /** 화면에 보이는 원값 — 후보 키 → 결과 칸 */
    static Double displayValue(ChessStatResult r, String key) {
        return switch (key) {
            case "delta_accuracy" -> r.engine().accuracy().delta();
            case "delta_acpl" -> r.engine().acpl().delta();
            case "delta_blunders" -> r.engine().blunders().delta();
            case "delta_opening_accuracy" -> r.engine().openingAccuracy().delta();
            case "delta_middlegame_accuracy" -> r.engine().middlegameAccuracy().delta();
            case "delta_endgame_accuracy" -> r.engine().endgameAccuracy().delta();
            case "color_split" -> r.colorSplit();
            case "strength_split" -> r.strength().strengthSplit();
            case "delta_comeback" -> r.comeback().deltaComeback();
            case "delta_clock_end" -> r.clock().deltaClockEnd();
            case "after_loss_delta" -> r.afterLoss().afterLossDelta();
            default -> null;
        };
    }

    /** @param reliableSampleGames 이보다 적은 게임으로 낸 값이면 insufficient */
    public static LightRequest request(List<Pick> picks, int deadlineMs, int reliableSampleGames) {
        List<Item> items = picks.stream().map(p -> item(p, reliableSampleGames)).toList();
        return new LightRequest(CONTEXT, items, deadlineMs);
    }

    static Item item(Pick p, int reliableSampleGames) {
        Metric m = METRICS.get(p.key());
        String state = state(p);
        return new Item(p.key(), m.label(), m.meaning(), valueText(p.key(), p.value()), direction(p.key(), state),
                degree(state), p.samples() < reliableSampleGames ? INSUFFICIENT : SUFFICIENT,
                rules(m.kind()), mustNot(m.kind(), state));
    }

    /** 엔진이 문장을 못 만든 항목에 칩이 쓰는 문장 — 숫자는 문장 끝 괄호 안에만 (엔진 NUMBER 검사와 같은 규칙) */
    public static String fallbackSentence(Pick p) {
        return direction(p.key(), state(p)) + " (" + valueText(p.key(), p.value()) + ").";
    }

    // ── 값 표기 ──────────────────────────────────────────────────────

    /** 비율(0 ~ 1) 차이라 ×100해서 %p로 보이는 지표 */
    static boolean isRate(String key) {
        return switch (key) {
            case "color_split", "strength_split", "delta_comeback", "delta_clock_end", "after_loss_delta" -> true;
            default -> false;
        };
    }

    /** 화면 자릿수로 반올림한 값 (부호 판단도 이 값으로 — 0.004 → 0.0 → zero) */
    static BigDecimal rounded(String key, double value) {
        if (isRate(key)) {
            return BigDecimal.valueOf(value).movePointRight(2).setScale(1, RoundingMode.HALF_UP);
        }
        int scale = "delta_blunders".equals(key) ? 2 : 1;
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    /** 예: +2.3%p · −12.0 · +0.25 */
    static String valueText(String key, double value) {
        BigDecimal r = rounded(key, value);
        String sign = r.signum() > 0 ? "+" : "";
        String unit = switch (key) {
            case "delta_acpl", "delta_blunders" -> "";
            default -> "%p";
        };
        return sign + r.toPlainString() + unit;
    }

    // ── 방향 문장 ────────────────────────────────────────────────────

    /**
     * 테트리스 칩과 같은 상태 7가지: high·low(범위 밖, 같은 쪽) · weak± (범위 밖인데 부호가 반대) · mid± (보통 범위 안) · zero
     */
    static String state(Pick p) {
        int sign = rounded(p.key(), p.value()).signum();
        if (sign == 0) {
            return "zero";
        }
        String s = sign > 0 ? "+" : "-";
        if ("normal".equals(p.zone())) {
            return "mid" + s;
        }
        if (("high".equals(p.zone()) && sign > 0) || ("low".equals(p.zone()) && sign < 0)) {
            return sign > 0 ? "high" : "low";
        }
        return "weak" + s;
    }

    static Degree degree(String state) {
        return switch (state) {
            case "high", "low" -> Degree.STRONG;
            case "mid+", "mid-" -> Degree.MID;
            case "weak+", "weak-" -> Degree.WEAK;
            default -> Degree.ZERO;
        };
    }

    /** 방향 문장 — 마침표 없음, 숫자·영어 없음. 세기는 degree와 맞춘다 */
    static String direction(String key, String state) {
        Metric m = METRICS.get(key);
        String name = m.label();
        return switch (m.kind()) {
            case RANK -> switch (state) {
                case "high" -> name + "에서 상대보다 뚜렷하게 앞섭니다";
                case "low" -> name + "에서 상대보다 뚜렷하게 밀립니다";
                case "mid+" -> name + "에서 상대보다 앞서는 편입니다";
                case "mid-" -> name + "에서 상대보다 밀리는 편입니다";
                case "weak+" -> name + "에서 상대보다 조금 앞서지만 그 폭은 작은 편입니다";
                case "weak-" -> name + "에서 상대보다 조금 밀리지만 그 폭은 작은 편입니다";
                default -> name + "에서 상대와 같은 수준입니다";
            };
            case COLOR -> switch (state) {
                case "high" -> "백으로 둘 때 점수율이 흑으로 둘 때보다 뚜렷하게 높습니다";
                case "low" -> "흑으로 둘 때 점수율이 백으로 둘 때보다 뚜렷하게 높습니다";
                case "mid+" -> "백으로 둘 때 점수율이 흑으로 둘 때보다 높은 편입니다";
                case "mid-" -> "흑으로 둘 때 점수율이 백으로 둘 때보다 높은 편입니다";
                case "weak+" -> "백으로 둘 때 점수율이 조금 높지만 그 차이는 작은 편입니다";
                case "weak-" -> "흑으로 둘 때 점수율이 조금 높지만 그 차이는 작은 편입니다";
                default -> "백과 흑으로 둘 때 점수율이 같은 수준입니다";
            };
            case STRENGTH -> switch (state) {
                case "high" -> "강한 상대를 만날 때 점수율이 약한 상대 때보다 오히려 뚜렷하게 높습니다";
                case "low" -> "강한 상대를 만나면 약한 상대 때보다 점수율이 뚜렷하게 떨어집니다";
                case "mid+" -> "강한 상대를 만날 때 점수율이 약한 상대 때보다 오히려 높은 편입니다";
                case "mid-" -> "강한 상대를 만나면 약한 상대 때보다 점수율이 떨어지는 편입니다";
                case "weak+" -> "강한 상대를 만날 때 점수율이 오히려 조금 높지만 그 폭은 작은 편입니다";
                case "weak-" -> "강한 상대를 만나면 점수율이 조금 떨어지지만 그 폭은 작은 편입니다";
                default -> "강한 상대와 약한 상대를 만날 때 점수율이 같은 수준입니다";
            };
            case COMEBACK -> switch (state) {
                case "high" -> "역전승 경향이 역전패 경향보다 뚜렷하게 강합니다";
                case "low" -> "역전패 경향이 역전승 경향보다 뚜렷하게 강합니다";
                case "mid+" -> "역전승 경향이 역전패 경향보다 강한 편입니다";
                case "mid-" -> "역전패 경향이 역전승 경향보다 강한 편입니다";
                case "weak+" -> "역전승 경향이 조금 강하지만 그 차이는 작은 편입니다";
                case "weak-" -> "역전패 경향이 조금 강하지만 그 차이는 작은 편입니다";
                default -> "역전승 경향과 역전패 경향이 같은 수준입니다";
            };
            case AFTER_LOSS -> switch (state) {
                case "high" -> "진 바로 다음 판의 점수율이 전체 점수율보다 뚜렷하게 높습니다";
                case "low" -> "진 바로 다음 판의 점수율이 전체 점수율보다 뚜렷하게 낮습니다";
                case "mid+" -> "진 바로 다음 판의 점수율이 전체 점수율보다 높은 편입니다";
                case "mid-" -> "진 바로 다음 판의 점수율이 전체 점수율보다 낮은 편입니다";
                case "weak+" -> "진 바로 다음 판의 점수율이 조금 높지만 그 차이는 작은 편입니다";
                case "weak-" -> "진 바로 다음 판의 점수율이 조금 낮지만 그 차이는 작은 편입니다";
                default -> "진 바로 다음 판의 점수율이 전체 점수율과 같은 수준입니다";
            };
        };
    }

    // ── 규칙 · 금지 낱말 ─────────────────────────────────────────────

    static List<String> rules(Kind kind) {
        return switch (kind) {
            case RANK -> List.of("비교 기준은 같은 게임의 상대입니다.",
                    "서술어는 '앞섭니다', '밀립니다'를 씁니다. '높습니다', '많습니다'는 쓰지 않습니다.");
            case COLOR -> List.of("비교 기준은 본인이 백으로 둔 게임과 흑으로 둔 게임입니다. '상대보다'는 쓰지 않습니다.");
            case STRENGTH -> List.of("비교 기준은 본인 기록 안의 강한 상대 구간과 약한 상대 구간입니다. '상대보다', '상대 대비'는 쓰지 않습니다.");
            case COMEBACK -> List.of("비교 기준은 역전승 경향(불리할 때 뒤집는 경향)과 역전패 경향(유리하다가 뒤집히는 경향)입니다. "
                    + "'역전승 경향', '역전패 경향'이라는 말로 쓰고, 몇 판 차이인지는 단정하지 않습니다.");
            case AFTER_LOSS -> List.of("비교 기준은 진 바로 다음 판과 전체 기록입니다. '상대'라는 말은 쓰지 않습니다.");
        };
    }

    /**
     * 공통 금지 낱말 + 묶음별 낱말 + 방향 반대 말(C3). 방향 반대 말은 칩이 준 방향과 반대인 서술어를 어미까지 붙인 꼴로 막는다
     * (근거표 v4 「반대 말 목록 — 체스 sentence」). 방향이 없는 상태(zero)와 COLOR · COMEBACK(주어로 방향을 나타냄)에는 넣지 않는다.
     * 엔진은 요약 검사에서 모든 항목의 낱말을 합쳐 보므로 요약에도 같이 걸린다 (C3 안 가, 12/27 윤세연).
     */
    static List<String> mustNot(Kind kind, String state) {
        List<String> words = new ArrayList<>(COMMON_MUST_NOT);
        switch (kind) {
            case COLOR -> words.add("상대보다");
            case STRENGTH -> words.addAll(List.of("상대보다", "상대 대비"));
            case AFTER_LOSS -> words.add("상대");
            default -> {
                // RANK·COMEBACK은 더하지 않음
            }
        }
        words.addAll(opposite(kind, state));
        return List.copyOf(words);
    }

    private static final List<String> RANK_UP_NOT = List.of("밀립니다", "밀리는", "밀리지", "밀리고", "밀린다");
    private static final List<String> RANK_DOWN_NOT = List.of("앞섭니다", "앞서는", "앞서지", "앞서고", "앞선다");
    private static final List<String> HIGH_NOT = List.of("높습니다", "높은 편", "높지만", "높고", "높다");

    /** 방향 반대 말 (C3). 위(+) = high · mid+ · weak+, 아래(−) = low · mid- · weak- */
    static List<String> opposite(Kind kind, String state) {
        boolean up = state.equals("high") || state.endsWith("+");
        boolean down = state.equals("low") || state.endsWith("-");
        if (!up && !down) {
            return List.of();
        }
        return switch (kind) {
            case RANK -> up ? RANK_UP_NOT : RANK_DOWN_NOT;
            case STRENGTH -> up
                    ? List.of("떨어집니다", "떨어지는", "떨어지지", "떨어지고", "떨어진다", "낮습니다", "낮은 편")
                    : HIGH_NOT;
            case AFTER_LOSS -> up
                    ? List.of("낮습니다", "낮은 편", "낮지만", "낮고", "낮다", "떨어집니다", "떨어지는")
                    : HIGH_NOT;
            case COLOR, COMEBACK -> List.of();
        };
    }
}
