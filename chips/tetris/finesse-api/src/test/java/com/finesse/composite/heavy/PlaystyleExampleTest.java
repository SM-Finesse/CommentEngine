package com.finesse.composite.heavy;

import static org.assertj.core.api.Assertions.assertThat;

import com.finesse.composite.heavy.PlaystyleExample.Entry;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 플레이스타일 묶은 각주 예시 (12/6) */
class PlaystyleExampleTest {

    @Test
    void 방향이_같은_성향끼리_묶고_두_묶음씩_한_문장() {
        // 12/6 301B-24 화면 값: Opener +0.08, Plonk +0.09, Stride -0.20, Inf DS -0.09
        List<Entry> entries = List.of(
                new Entry("Opener 성향", "+0.08", "mid+"),
                new Entry("Plonk 성향", "+0.09", "mid+"),
                new Entry("Stride 성향", "-0.20", "low"),
                new Entry("Infinite Downstack 성향", "-0.09", "mid-"));

        assertThat(PlaystyleExample.build(entries, "상대 대비")).isEqualTo(
                "상대 대비 Opener 성향(+0.08)과 Plonk 성향(+0.09)은 조금 짙지만 차이는 크지 않고, "
                        + "Stride 성향(-0.20)은 옅게 나타납니다. "
                        + "Infinite Downstack 성향(-0.09)은 상대보다 조금 옅지만 차이는 크지 않습니다.");
    }

    @Test
    void 묶음이_하나면_한_문장_셋이면_이름을_쉼표로() {
        List<Entry> same = List.of(
                new Entry("Opener 성향", "+0.30", "high"),
                new Entry("Plonk 성향", "+0.20", "high"),
                new Entry("Stride 성향", "+0.25", "high"));

        assertThat(PlaystyleExample.build(same, "맞붙은 상대들에 비해"))
                .isEqualTo("맞붙은 상대들에 비해 Opener 성향(+0.30), Plonk 성향(+0.20)과 Stride 성향(+0.25)은 짙게 나타납니다.");
    }

    @Test
    void 값이_0이면_상대와_같습니다_비교_기준이_없으면_상대보다() {
        List<Entry> entries = List.of(
                new Entry("Opener 성향", "0", "zero"),
                new Entry("Plonk 성향", "-0.30", "low"));

        assertThat(PlaystyleExample.build(entries, null))
                .isEqualTo("Opener 성향(0)은 상대와 같고, Plonk 성향(-0.30)은 상대보다 옅게 나타납니다.");
    }

    @Test
    void 항목이_없으면_null() {
        assertThat(PlaystyleExample.build(List.of(), "상대 대비")).isNull();
    }

    @Test
    void 조사는_받침으로() {
        assertThat(PlaystyleExample.topic("수비 비중")).isEqualTo("은");
        assertThat(PlaystyleExample.topic("가비지 처리 성향")).isEqualTo("은");
        assertThat(PlaystyleExample.topic("공방 능력 변화")).isEqualTo("는");
    }
}
