package com.finesse.chess.calc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finesse.chess.calc.highlight.HighlightJudge;
import com.finesse.chess.calc.highlight.HighlightJudgement;
import com.finesse.chess.calc.highlight.HighlightSelector;
import com.finesse.chess.calc.highlight.HighlightSettings;
import com.finesse.chess.calc.highlight.HighlightZone;
import com.finesse.chess.calc.highlight.JudgedMetric;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** TETR.IO 판정 시험과 같은 경계값 (설계서 9장 7단계) */
class HighlightTest {

    final HighlightSettings settings = HighlightSettings.defaults();
    final HighlightJudge judge = new HighlightJudge(settings);
    final HighlightSelector selector = new HighlightSelector(settings);

    static JudgedMetric find(HighlightJudgement j, String key) {
        return j.metrics().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow();
    }

    @Test
    void 경계값은_NORMAL_벗어난_정도는_범위_폭_대비_둘째_자리() {
        Map<String, Double> v = new HashMap<>();
        v.put("delta_accuracy", 3.0);     // q3 그대로 → NORMAL
        v.put("delta_acpl", 16.0);        // q3 8 + 폭 16의 0.5 → +0.50
        v.put("delta_blunders", -0.3001); // q1보다 아주 조금 작음 → −0.01 (0.00이 아니라 최소값)
        HighlightJudgement j = judge.judge(v, null);
        assertThat(j.metrics()).hasSize(11);
        assertThat(find(j, "delta_accuracy").zone()).isEqualTo(HighlightZone.NORMAL);
        assertThat(find(j, "delta_accuracy").edgeGap()).isZero();
        assertThat(find(j, "delta_acpl").zone()).isEqualTo(HighlightZone.HIGH);
        assertThat(find(j, "delta_acpl").deviation()).isEqualTo(0.5);
        assertThat(find(j, "delta_blunders").zone()).isEqualTo(HighlightZone.LOW);
        assertThat(find(j, "delta_blunders").deviation()).isEqualTo(-0.01);
        assertThat(find(j, "color_split").zone()).isEqualTo(HighlightZone.NONE);
        assertThat(j.rangesVersion()).startsWith("provisional-");
    }

    @Test
    void 역전은_축소값으로_판정하고_기회가_0이면_NONE() {
        // (10 + 20·0.2)/(10 + 20) − (0 + 20·0.2)/(10 + 20) = 14/30 − 4/30 = 0.3333 → q3 0.10 위
        HighlightJudgement j = judge.judge(Map.of(), new HighlightJudge.ComebackCounts(10, 10, 10, 0));
        JudgedMetric c = find(j, "delta_comeback");
        assertThat(c.zone()).isEqualTo(HighlightZone.HIGH);
        assertThat(c.value()).isCloseTo(1.0 / 3, org.assertj.core.api.Assertions.within(1e-12));
        assertThat(find(judge.judge(Map.of(), new HighlightJudge.ComebackCounts(0, 0, 5, 1)), "delta_comeback").zone())
                .isEqualTo(HighlightZone.NONE);
    }

    @Test
    void 선정은_같은_그룹_둘째부터_감점하고_모자라면_NORMAL로_채운다() {
        Map<String, Double> v = new HashMap<>();
        v.put("delta_accuracy", 3.0 + 6.0 * 0.8);   // engine +0.80
        v.put("delta_acpl", 8.0 + 16.0 * 0.6);      // engine +0.60 → 0.30
        v.put("after_loss_delta", 0.06 + 0.12 * 0.4); // single +0.40
        v.put("strength_split", -0.20);             // NORMAL, edgeGap 0.05/0.25 = 0.2
        v.put("delta_clock_end", 0.0);              // NORMAL, edgeGap 0.5
        List<JudgedMetric> picks = selector.select(judge.judge(v, null).metrics());
        assertThat(picks).extracting(JudgedMetric::key).containsExactly("delta_accuracy", "after_loss_delta", "delta_acpl");

        Map<String, Double> few = Map.of("strength_split", -0.20, "delta_clock_end", 0.0);
        assertThat(selector.select(judge.judge(few, null).metrics())).extracting(JudgedMetric::key)
                .containsExactly("strength_split", "delta_clock_end");
    }

    @Test
    void 설정으로_범위를_덮어쓰고_모르는_지표는_오류() {
        HighlightSettings s = new HighlightSettings("ref-x", null, null, null, null,
                Map.of("delta-acpl", new HighlightSettings.Range(new BigDecimal("-1"), new BigDecimal("1"))));
        assertThat(s.ranges().get("delta_acpl").q3()).isEqualByComparingTo("1");
        assertThat(s.ranges()).hasSize(11);
        assertThatThrownBy(() -> new HighlightSettings(null, null, null, null, null,
                Map.of("delta_apm", new HighlightSettings.Range(BigDecimal.ZERO, BigDecimal.ONE))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
