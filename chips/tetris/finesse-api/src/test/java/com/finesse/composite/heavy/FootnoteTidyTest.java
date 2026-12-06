package com.finesse.composite.heavy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 각주의 이름 뒤 쌍점 다듬기 (12/6) */
class FootnoteTidyTest {

    static final List<String> PLAYSTYLE = List.of("Opener 성향", "Plonk 성향", "Stride 성향", "Infinite Downstack 성향");

    @Test
    void 이름_뒤_쌍점은_주제_조사로() {
        // 12/6 301B-24에서 실제 AI가 쓴 각주
        String ai = "Opener 성향: 상대보다 조금 짙지만 차이는 크지 않습니다 (+0.08). "
                + "Plonk 성향: 상대보다 조금 짙지만 차이는 크지 않습니다 (+0.09). "
                + "Stride 성향: 상대보다 옅게 나타납니다 (-0.20). "
                + "Infinite Downstack 성향: 상대보다 조금 옅지만 차이는 크지 않습니다 (-0.09).";

        assertThat(FootnoteTidy.apply(ai, PLAYSTYLE)).isEqualTo(
                "Opener 성향은 상대보다 조금 짙지만 차이는 크지 않습니다 (+0.08). "
                        + "Plonk 성향은 상대보다 조금 짙지만 차이는 크지 않습니다 (+0.09). "
                        + "Stride 성향은 상대보다 옅게 나타납니다 (-0.20). "
                        + "Infinite Downstack 성향은 상대보다 조금 옅지만 차이는 크지 않습니다 (-0.09).");
    }

    @Test
    void 쌍점_뒤에_같은_이름이_또_오면_앞만_뗀다() {
        assertThat(FootnoteTidy.apply("Opener 성향: Opener 성향은 상대보다 짙게 나타납니다.", PLAYSTYLE))
                .isEqualTo("Opener 성향은 상대보다 짙게 나타납니다.");
    }

    @Test
    void 쌍점이_없으면_그대로() {
        String ok = "상대 대비 Opener 성향(+0.08)과 Plonk 성향(+0.09)은 조금 짙지만 차이는 크지 않습니다.";
        assertThat(FootnoteTidy.apply(ok, PLAYSTYLE)).isEqualTo(ok);
        assertThat(FootnoteTidy.apply(null, PLAYSTYLE)).isNull();
    }
}
