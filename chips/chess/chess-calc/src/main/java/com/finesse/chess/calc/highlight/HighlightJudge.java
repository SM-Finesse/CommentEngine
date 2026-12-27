package com.finesse.chess.calc.highlight;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 하이라이트 1단계 — 판정. TETR.IO HighlightJudge(설계서 30.3절)를 옮긴 것: 경계값은 NORMAL, 벗어난 정도 = 범위 폭 대비,
 * HALF_UP 둘째 자리, 범위 밖 최소 ±0.01. 계산은 BigDecimal (반올림 경계에서 double 오차로 결과가 바뀌지 않게).
 */
public final class HighlightJudge {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal MIN_SHOWN = new BigDecimal("0.01");

    private final HighlightSettings settings;

    public HighlightJudge(HighlightSettings settings) {
        this.settings = settings;
    }

    /**
     * delta_comeback 축소 판정에 쓰는 역전 횟수
     *
     * @param opportunities        역전 기회
     * @param won                  역전 성공
     * @param againstOpportunities 역전 허용 기회
     * @param againstLost          역전당함
     */
    public record ComebackCounts(int opportunities, int won, int againstOpportunities, int againstLost) {
    }

    /**
     * @param values  후보 키 → 원값 (delta_comeback 제외, 없으면 null)
     * @param comeback delta_comeback 판정용 횟수
     * @return 판정 11개, picks는 빈 목록
     */
    public HighlightJudgement judge(Map<String, Double> values, ComebackCounts comeback) {
        List<JudgedMetric> out = new ArrayList<>(HighlightSettings.METRICS.size());
        for (String key : HighlightSettings.METRICS) {
            HighlightSettings.Range range = settings.ranges().get(key);
            out.add("delta_comeback".equals(key) ? judgeComeback(comeback, range) : judgeValue(key, values.get(key), range));
        }
        return new HighlightJudgement(settings.rangesVersion(), out, List.of());
    }

    /** 축소값 = (성공 + k·p0)/(기회 + k) − (역전당함 + k·q0)/(허용 기회 + k). 기회 중 하나라도 0이면 NONE */
    private JudgedMetric judgeComeback(ComebackCounts c, HighlightSettings.Range range) {
        String key = "delta_comeback";
        if (c == null || c.opportunities() <= 0 || c.againstOpportunities() <= 0) {
            return none(key, range);
        }
        BigDecimal k = BigDecimal.valueOf(settings.comebackShrinkK());
        BigDecimal rate = shrink(c.won(), c.opportunities(), k, settings.comebackPriorRate());
        BigDecimal against = shrink(c.againstLost(), c.againstOpportunities(), k, settings.comebackAgainstPriorRate());
        return judge(key, rate.subtract(against, MC), range);
    }

    private static BigDecimal shrink(int hits, int chances, BigDecimal k, BigDecimal prior) {
        return BigDecimal.valueOf(hits).add(k.multiply(prior, MC), MC)
                .divide(BigDecimal.valueOf(chances).add(k, MC), MC);
    }

    private static JudgedMetric judgeValue(String key, Double raw, HighlightSettings.Range range) {
        if (raw == null || raw.isNaN() || raw.isInfinite()) {
            return none(key, range);
        }
        return judge(key, BigDecimal.valueOf(raw), range);
    }

    private static JudgedMetric judge(String key, BigDecimal v, HighlightSettings.Range range) {
        BigDecimal q1 = range.q1();
        BigDecimal q3 = range.q3();
        BigDecimal w = range.width();
        if (v.compareTo(q3) > 0) {
            return metric(key, v, range, HighlightZone.HIGH, shown(v.subtract(q3, MC).divide(w, MC)), null);
        }
        if (v.compareTo(q1) < 0) {
            return metric(key, v, range, HighlightZone.LOW, shown(q1.subtract(v, MC).divide(w, MC).negate()), null);
        }
        BigDecimal gap = v.subtract(q1, MC).min(q3.subtract(v, MC)).divide(w, MC);
        return metric(key, v, range, HighlightZone.NORMAL, 0.0, gap.doubleValue());
    }

    /** 셋째 자리에서 HALF_UP → 둘째 자리. 범위 밖인데 0.00이면 ±0.01 */
    static double shown(BigDecimal d) {
        BigDecimal s = d.setScale(2, RoundingMode.HALF_UP);
        if (s.signum() == 0) {
            s = d.signum() > 0 ? MIN_SHOWN : MIN_SHOWN.negate();
        }
        return s.doubleValue();
    }

    private static JudgedMetric metric(String key, BigDecimal v, HighlightSettings.Range range, HighlightZone zone,
                                       Double deviation, Double edgeGap) {
        return new JudgedMetric(key, HighlightSettings.groupOf(key), v.doubleValue(), range.q1().doubleValue(),
                range.q3().doubleValue(), zone, deviation, edgeGap);
    }

    private static JudgedMetric none(String key, HighlightSettings.Range range) {
        return new JudgedMetric(key, HighlightSettings.groupOf(key), null, range.q1().doubleValue(),
                range.q3().doubleValue(), HighlightZone.NONE, null, null);
    }
}
