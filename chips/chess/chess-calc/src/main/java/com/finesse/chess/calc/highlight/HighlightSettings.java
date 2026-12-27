package com.finesse.chess.calc.highlight;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 하이라이트 판정·선정 설정 (설계서 6장, TETR.IO HighlightProperties와 같은 구조).
 * <p>
 * <b>보통 범위는 임시값이다</b> (설계서 6.2절 「미정」). 참조 데이터(lichess 월간 DB)로 범위를 정하기 전까지
 * 판정은 동작하지만 범위는 이 파일의 제안값이며, 버전 이름이 {@code provisional-}로 시작한다. 설정으로 덮어쓸 수 있다.
 * 체스는 시간 규칙·레이팅 구간 묶음이 아직 없어 기본 범위 하나만 쓴다.
 */
public record HighlightSettings(
        String rangesVersion,
        BigDecimal groupPenalty,
        Integer comebackShrinkK,
        BigDecimal comebackPriorRate,
        BigDecimal comebackAgainstPriorRate,
        Map<String, Range> ranges) {

    /** 후보 11개, 고정 순서 (설계서 6.1절) */
    public static final List<String> METRICS = List.of(
            "delta_accuracy", "delta_acpl", "delta_blunders",
            "delta_opening_accuracy", "delta_middlegame_accuracy", "delta_endgame_accuracy",
            "color_split", "strength_split", "delta_comeback", "delta_clock_end", "after_loss_delta");

    public static final String DEFAULT_RANGES_VERSION = "provisional-2026-12-23";

    /**
     * 임시 보통 범위 (q1, q3). 단위: 정확도 %p, 손실 센티폰, 블런더 판당 개수, 그 밖은 0 ~ 1 비율 차.
     * Δ 지표는 0을 가운데 두고, color_split(백이 조금 유리)·strength_split(강한 상대에게 점수율이 떨어짐)은 쏠린 쪽으로 잡았다.
     */
    public static final Map<String, Range> DEFAULT_RANGES = ranges(
            "-3.0", "3.0", "-8.0", "8.0", "-0.30", "0.30",
            "-4.0", "4.0", "-4.0", "4.0", "-5.0", "5.0",
            "-0.02", "0.12", "-0.40", "-0.15", "-0.10", "0.10", "-0.08", "0.08", "-0.06", "0.06");

    public record Range(BigDecimal q1, BigDecimal q3) {
        public Range {
            if (q1 == null || q3 == null || q1.compareTo(q3) >= 0) {
                throw new IllegalArgumentException("보통 범위는 q1 < q3여야 합니다: " + q1 + " ~ " + q3);
            }
        }

        public BigDecimal width() {
            return q3.subtract(q1);
        }
    }

    public HighlightSettings {
        rangesVersion = rangesVersion == null || rangesVersion.isBlank() ? DEFAULT_RANGES_VERSION : rangesVersion.trim();
        groupPenalty = groupPenalty == null ? new BigDecimal("0.5") : groupPenalty;
        if (groupPenalty.signum() <= 0 || groupPenalty.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("group-penalty는 0 < 값 ≤ 1: " + groupPenalty);
        }
        comebackShrinkK = comebackShrinkK == null ? 20 : comebackShrinkK;
        if (comebackShrinkK < 0) {
            throw new IllegalArgumentException("comeback-shrink-k는 0 이상: " + comebackShrinkK);
        }
        // p0·q0: 참조 데이터 전체 비율로 정하기 전까지 설정값 (설계서 5.6절)
        comebackPriorRate = rate(comebackPriorRate, new BigDecimal("0.20"), "comeback-prior-rate");
        comebackAgainstPriorRate = rate(comebackAgainstPriorRate, new BigDecimal("0.20"), "comeback-against-prior-rate");
        ranges = merge(ranges);
    }

    public static HighlightSettings defaults() {
        return new HighlightSettings(null, null, null, null, null, null);
    }

    /** 선정 그룹 — 엔진 3개, 국면 3개, 나머지는 각자 한 그룹 (설계서 6.1절) */
    public static String groupOf(String key) {
        return switch (key) {
            case "delta_accuracy", "delta_acpl", "delta_blunders" -> "engine";
            case "delta_opening_accuracy", "delta_middlegame_accuracy", "delta_endgame_accuracy" -> "phase";
            default -> key;
        };
    }

    private static BigDecimal rate(BigDecimal v, BigDecimal fallback, String name) {
        BigDecimal r = v == null ? fallback : v;
        if (r.signum() < 0 || r.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(name + "는 0 ~ 1: " + r);
        }
        return r;
    }

    /** 기본 범위 위에 설정을 덮어쓴다. 키는 delta_acpl·delta-acpl 어느 형태든 된다. 모르는 키는 오류 */
    private static Map<String, Range> merge(Map<String, Range> override) {
        Map<String, Range> out = new LinkedHashMap<>(DEFAULT_RANGES);
        if (override != null) {
            for (Map.Entry<String, Range> e : override.entrySet()) {
                String norm = e.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                String key = METRICS.stream().filter(m -> m.replace("_", "").equals(norm)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("알 수 없는 지표: " + e.getKey()));
                out.put(key, e.getValue());
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, Range> ranges(String... q) {
        Map<String, Range> out = new LinkedHashMap<>();
        for (int i = 0; i < METRICS.size(); i++) {
            out.put(METRICS.get(i), new Range(new BigDecimal(q[2 * i]), new BigDecimal(q[2 * i + 1])));
        }
        return Collections.unmodifiableMap(out);
    }
}
