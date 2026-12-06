package com.commentengine.engine.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import com.commentengine.api.Degree;
import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.Section;
import com.commentengine.engine.check.CheckCode;
import com.commentengine.engine.check.SentenceChecker;
import com.commentengine.engine.check.TemplateKind;
import com.commentengine.engine.check.Tidy;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * section 틀(section-v2)의 예시 문장과 검사 설정이 서로 맞는지 본다.
 *
 * <p>12/6 실제 AI(11·13번)는 입력을 거의 그대로 옮겨 적었다. 그래서 틀이 주는 예시 문장을 모델이 그대로 옮겨도
 * (줄마다 / 한 줄로) 같은 틀의 검사를 모두 넘어야 한다. 틀 문구나 길이 범위를 바꿀 때 이 시험이 먼저 깨진다.
 */
class SectionExampleTest {

    private static final Path PROMPTS = Path.of("../../config-repo/prompts");

    private final PromptTemplates templates = PromptTemplates.load(PROMPTS);
    private final PromptBuilder builder = new PromptBuilder(templates);
    private final SentenceChecker checker = new SentenceChecker(templates.get(TemplateKind.SECTION).check());

    /** 값 모양을 고루 섞은 항목 4개 (부호 있는 작은 값, 소수 첫째 자리, 부호 없는 비율, 0) */
    private static final List<Item> FOUR = List.of(
            item("a", "평균 점수", "+0.0001", "평균 점수가 이전 기록보다 조금 높지만 차이는 크지 않습니다."),
            item("b", "응답 속도", "-12.3", "응답 속도가 이전 기록보다 느린 편입니다"),
            item("c", "처리 비율", "0.33", "처리 비율이 오류 비율보다 높습니다"),
            item("d", "오류 비율", "0", "오류 비율은 이전 기록과 같습니다"));

    private static Item item(String key, String label, String valueText, String direction) {
        return new Item(key, label, "뜻 문장", valueText, direction, Degree.MID, "sufficient", List.of(), List.of());
    }

    /** user 메시지에서 '챕터:' 다음 줄들 = 항목마다 하나씩인 예시 문장 */
    private List<String> examples(List<Item> items) {
        String user = builder.section(new EngineContext("시험 페이지", List.of("다른 사람과 비교하지 마세요.")),
                new Section("s1", "처리 성능", "요청을 처리하는 힘을 봅니다."), items).get(1).content();
        List<String> lines = List.of(user.split("\n"));
        assertThat(lines.get(0)).isEqualTo("챕터: 처리 성능");
        return lines.subList(1, lines.size());
    }

    private List<CheckCode> failed(String modelText, List<Item> items) {
        return checker.check(Tidy.apply(modelText), items, TemplateKind.SECTION).failedCodes();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void 예시를_줄마다_그대로_옮겨도_검사를_모두_넘는다(int count) {
        List<Item> items = FOUR.subList(0, count);
        List<String> examples = examples(items);

        assertThat(examples).hasSize(count);
        assertThat(failed(String.join("\n", examples), items)).isEmpty();
    }

    @Test
    void 예시를_한_줄로_이어도_목록_기호를_붙여도_넘는다() {
        List<String> examples = examples(FOUR);

        assertThat(failed(String.join(" ", examples), FOUR)).isEmpty();
        assertThat(failed("- " + String.join("\n- ", examples), FOUR)).isEmpty();
    }

    @Test
    void 값_괄호를_빼고_옮겨도_넘는다() {
        assertThat(failed("평균 점수가 이전 기록보다 조금 높지만 차이는 크지 않습니다.", FOUR.subList(0, 1))).isEmpty();
        assertThat(failed("오류 비율은 이전 기록과 같습니다.", FOUR.subList(3, 4))).isEmpty();
    }

    @Test
    void 실제_AI가_12월6일처럼_입력_이름표를_베끼면_떨어진다() {
        // section-v1 입력 줄("- 이름: 값 X, 방향: …")을 그대로 옮긴 모양 — 화면에 나가면 안 된다
        String copiedV1 = "- 평균 점수: 값 +0.0001, 방향: 평균 점수가 이전 기록보다 조금 높지만 차이는 크지 않습니다\n"
                + "- 응답 속도: 값 -12.3, 방향: 응답 속도가 이전 기록보다 느린 편입니다";

        assertThat(failed(copiedV1, FOUR.subList(0, 2))).contains(CheckCode.NUMBER, CheckCode.LEAK);
    }

    @Test
    void 지시문을_옮기거나_너무_짧으면_떨어진다() {
        assertThat(failed("예시 문장: 응답 속도가 이전 기록보다 느린 편입니다 (-12.3).", FOUR.subList(1, 2)))
                .contains(CheckCode.LEAK);
        assertThat(failed("각주: 응답 속도가 이전 기록보다 느린 편입니다 (-12.3).", FOUR.subList(1, 2)))
                .contains(CheckCode.LEAK);
        assertThat(failed("느립니다 (-12.3).", FOUR.subList(1, 2))).contains(CheckCode.FORMAT);
    }
}
