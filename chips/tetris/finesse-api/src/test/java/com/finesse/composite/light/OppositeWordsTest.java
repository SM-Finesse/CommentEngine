package com.finesse.composite.light;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** C3 방향 반대 말 — 근거표 v4 「반대 말 목록 — 테트리스 sentence」 */
class OppositeWordsTest {

    static final LightMetrics METRICS = LightMetrics.load(Path.of("../config/light-metrics.json"));
    static final LightCommentTemplates T = new LightCommentTemplates(METRICS);
    static final List<String> STATES = List.of("high", "mid+", "weak+", "zero", "weak-", "mid-", "low");

    @Test
    void 칩이_준_방향_문장은_자기_반대_말에_걸리지_않는다() {
        for (String key : METRICS.metrics().keySet()) {
            String group = METRICS.metric(key).group();
            for (String state : STATES) {
                String direction = T.direction(key, state);
                assertThat(LightRequestBuilder.opposite(group, state))
                        .as("%s %s: %s", key, state, direction)
                        .noneMatch(direction::contains);
            }
        }
    }

    @Test
    void 반대_방향_문장은_걸린다() {
        int checked = 0;
        for (String key : METRICS.metrics().keySet()) {
            String group = METRICS.metric(key).group();
            if (LightCommentTemplates.COMEBACK.equals(group)) {
                continue;
            }
            for (String[] pair : new String[][] {{"high", "low"}, {"mid+", "mid-"}, {"low", "high"}, {"mid-", "mid+"}}) {
                String wrong = T.direction(key, pair[1]);
                assertThat(LightRequestBuilder.opposite(group, pair[0]))
                        .as("%s %s인데 %s", key, pair[0], wrong)
                        .anyMatch(wrong::contains);
                checked++;
            }
        }
        assertThat(checked).isPositive();
    }

    @Test
    void 방향이_없거나_역전_지표면_더하지_않는다() {
        assertThat(LightRequestBuilder.opposite(LightCommentTemplates.RANK, "zero")).isEmpty();
        assertThat(LightRequestBuilder.opposite(LightCommentTemplates.COMEBACK, "high")).isEmpty();
        assertThat(LightRequestBuilder.opposite(LightCommentTemplates.CHEESE, "low")).contains("짙습니다", "강합니다");
    }
}
