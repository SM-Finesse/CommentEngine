package com.commentengine.engine.check;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TidyTest {

    @Test
    void 한_줄_문장은_그대로다() {
        assertThat(Tidy.apply("평균 점수가 높은 편입니다 (+12.3%)")).isEqualTo("평균 점수가 높은 편입니다 (+12.3%)");
    }

    @Test
    void null은_null이다() {
        assertThat(Tidy.apply(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void 여러_줄을_빈칸_하나로_잇는다(String lineBreak) {
        assertThat(Tidy.apply("평균 점수가 높은 편입니다." + lineBreak + "공격은 앞서는 흐름입니다."))
                .isEqualTo("평균 점수가 높은 편입니다. 공격은 앞서는 흐름입니다.");
    }

    @Test
    void 줄_앞_목록_기호를_뗀다() {
        String listed = "- 평균 점수가 높은 편입니다.\n* 공격은 앞서는 흐름입니다.\n• 수비는 비슷합니다.\n1. 끝입니다.\n2) 정말 끝.";
        assertThat(Tidy.apply(listed))
                .isEqualTo("평균 점수가 높은 편입니다. 공격은 앞서는 흐름입니다. 수비는 비슷합니다. 끝입니다. 정말 끝.");
    }

    @Test
    void 빈_줄과_겹친_빈칸을_정리한다() {
        assertThat(Tidy.apply("  평균   점수가\n\n\n높은 편입니다.  ")).isEqualTo("평균 점수가 높은 편입니다.");
    }

    @Test
    void 기호_뒤에_빈칸이_없으면_값으로_보고_둔다() {
        assertThat(Tidy.apply("-3% 차이로 앞섭니다")).isEqualTo("-3% 차이로 앞섭니다");
    }

    @Test
    void 다듬은_문장은_FORMAT_검사를_통과할_수_있다() {
        SentenceChecker checker = new SentenceChecker(
                new CheckSettings(10, 40, java.util.Map.of(), java.util.List.of()));
        com.commentengine.api.Item item = new com.commentengine.api.Item(
                "k1", "평균 점수", "뜻", "+12.3%", "방향 문장",
                com.commentengine.api.Degree.MID, "sufficient", java.util.List.of(), java.util.List.of());
        String raw = "- 평균 점수가\n- 높은 편입니다";
        assertThat(checker.check(raw, item, TemplateKind.SENTENCE).failedCodes()).contains(CheckCode.FORMAT);
        assertThat(checker.check(Tidy.apply(raw), item, TemplateKind.SENTENCE).failedCodes()).isEmpty();
    }
}
