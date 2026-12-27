package com.finesse.composite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** 측정용 씨앗 (measure.seed) */
class MeasureSeedTest {

    private static int[] draws(Random r) {
        return IntStream.range(0, 20).map(i -> r.nextInt(5)).toArray();
    }

    @Test
    void 설정_글자() {
        assertThat(MeasureSeed.parse(null)).isNull();
        assertThat(MeasureSeed.parse("")).isNull();
        assertThat(MeasureSeed.parse(" ")).isNull();
        assertThat(MeasureSeed.parse(" 20261229 ")).isEqualTo(20261229L);
        assertThatThrownBy(() -> MeasureSeed.parse("abc")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 같은_값이면_같은_순서() {
        int[] a = draws(MeasureSeed.random(7, "light", "user_a", "2026-11-24T08:00:00Z"));
        int[] b = draws(MeasureSeed.random(7, "light", "user_a", "2026-11-24T08:00:00Z"));
        assertThat(a).isEqualTo(b);
    }

    @Test
    void 값이_하나라도_다르면_다른_순서() {
        int[] base = draws(MeasureSeed.random(7, "light", "user_a", "t1"));
        assertThat(draws(MeasureSeed.random(8, "light", "user_a", "t1"))).isNotEqualTo(base);
        assertThat(draws(MeasureSeed.random(7, "heavy", "user_a", "t1"))).isNotEqualTo(base);
        assertThat(draws(MeasureSeed.random(7, "light", "user_b", "t1"))).isNotEqualTo(base);
        assertThat(draws(MeasureSeed.random(7, "light", "user_a", "t2"))).isNotEqualTo(base);
        // 이어 붙인 글자가 같아도 자리가 다르면 다르다
        assertThat(draws(MeasureSeed.random(7, "ab", "c"))).isNotEqualTo(draws(MeasureSeed.random(7, "a", "bc")));
    }
}
