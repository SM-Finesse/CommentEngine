package com.finesse.composite.light;

import static org.assertj.core.api.Assertions.assertThat;

import com.finesse.tetris.api.StatsResponse.MetricReliability;
import org.junit.jupiter.api.Test;

/** C6 신뢰도 단계 — 근거표 v4 「결정 (12/23)」 테트리스 줄 */
class ReliabilityLevelTest {

    @Test
    void 표본_부족이_2단계뿐이면_moderate_그밖의_표본_부족은_insufficient_없으면_sufficient() {
        assertThat(LightRequestBuilder.level(null)).isEqualTo("sufficient");
        assertThat(LightRequestBuilder.level(new MetricReliability("caution", null, true, null))).isEqualTo("sufficient");
        assertThat(LightRequestBuilder.level(new MetricReliability(null, true, null, null))).isEqualTo("insufficient");
        assertThat(LightRequestBuilder.level(new MetricReliability(null, true, null, true))).isEqualTo("moderate");
    }
}
