package com.finesse.chess.calc.highlight;

import java.util.List;

/**
 * 판정·선정 결과.
 *
 * @param rangesVersion 판정에 쓴 보통 범위 버전 (참조 데이터로 정하기 전에는 provisional-…)
 * @param metrics       판정 11개, 고정 순서 (설계서 6.1절)
 * @param picks         선정 0 ~ 3개
 */
public record HighlightJudgement(String rangesVersion, List<JudgedMetric> metrics, List<JudgedMetric> picks) {

    public HighlightJudgement {
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
        picks = picks == null ? List.of() : List.copyOf(picks);
    }
}
