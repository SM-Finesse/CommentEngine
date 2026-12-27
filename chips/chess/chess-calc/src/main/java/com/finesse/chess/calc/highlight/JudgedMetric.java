package com.finesse.chess.calc.highlight;

/**
 * 후보 하나의 판정 결과 (TETR.IO JudgedMetric과 같은 칸).
 *
 * @param value     판정에 쓴 값(반올림 안 함). delta_comeback은 축소값
 * @param deviation 벗어난 정도 표시값(소수 둘째 자리, 범위 밖 최소 ±0.01). NORMAL은 0.0, NONE은 null
 * @param edgeGap   NORMAL일 때만 — 가까운 경계까지 거리 ÷ 범위 폭
 */
public record JudgedMetric(
        String key,
        String group,
        Double value,
        double q1,
        double q3,
        HighlightZone zone,
        Double deviation,
        Double edgeGap) {
}
