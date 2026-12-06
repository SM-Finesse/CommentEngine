package com.commentengine.engine.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.commentengine.api.Degree;
import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.Section;
import com.commentengine.engine.Message;
import com.commentengine.engine.check.TemplateKind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 레포의 실제 틀(config-repo/prompts)을 읽고 조립한다. 시험 작업 폴더는 이 모듈 폴더 */
class PromptTest {

    static final Path PROMPTS = Path.of("../../config-repo/prompts");

    private final PromptTemplates templates = PromptTemplates.load(PROMPTS);
    private final PromptBuilder builder = new PromptBuilder(templates);

    private static Item item(String label, String meaning, String direction, Degree degree, String reliability,
                             List<String> rules) {
        return new Item("k", label, meaning, "+12.3%", direction, degree, reliability, rules, List.of());
    }

    private static Item item(String label, String direction, String reliability) {
        return item(label, "뜻 문장", direction, Degree.MID, reliability, List.of());
    }

    private static List<String> lines(Message m) {
        return Arrays.asList(m.content().split("\n"));
    }

    /** 조립 결과에 남으면 안 되는 것: {{ · 빈 "- " 줄 */
    private static void assertClean(List<Message> messages) {
        for (Message m : messages) {
            assertThat(m.content()).doesNotContain("{{", "}}");
            assertThat(lines(m)).noneMatch(l -> l.strip().equals("-"));
        }
    }

    // ---- 틀 읽기

    @Test
    void 레포의_틀_3개를_읽는다() {
        Template sentence = templates.get(TemplateKind.SENTENCE);
        assertThat(sentence.version()).isEqualTo("sentence-v1");
        assertThat(sentence.check().minLength()).isEqualTo(40);
        assertThat(sentence.check().maxLength()).isEqualTo(60);
        assertThat(sentence.decoding().maxTokens()).isEqualTo(119);
        assertThat(sentence.check().degreeForbidden()).containsKeys(Degree.values());
        assertThat(sentence.check().leakMarkers()).contains("지표:", "{{");
        assertThat(sentence.degreeRules()).containsKeys("strong", "weak", "mid", "zero");

        Template summary = templates.get(TemplateKind.SUMMARY);
        assertThat(summary.version()).isEqualTo("summary-v2");
        assertThat(summary.check().minLength()).isEqualTo(70);
        assertThat(summary.check().degreeForbidden()).isEmpty();
        assertThat(summary.itemLine()).isNotBlank();

        Template section = templates.get(TemplateKind.SECTION);
        assertThat(section.version()).isEqualTo("section-v2");
        assertThat(section.check().minLength()).isEqualTo(15);
        assertThat(section.check().maxLength()).isEqualTo(250);
        assertThat(section.check().degreeForbidden()).isEmpty();
        assertThat(section.check().leakMarkers()).contains("챕터:", "방향:", "예시");
    }

    @Test
    void 틀_파일이_없으면_시작할_때_실패한다(@TempDir Path dir) {
        assertThatThrownBy(() -> PromptTemplates.load(dir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sentence.yml");
    }

    @Test
    void 필수_칸이_없으면_시작할_때_실패한다(@TempDir Path dir) throws IOException {
        copyPrompts(dir);
        replaceIn(dir.resolve("summary.yml"), "version: summary-v2", "");

        assertThatThrownBy(() -> PromptTemplates.load(dir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("version");
    }

    @Test
    void 모르는_강도가_있으면_시작할_때_실패한다(@TempDir Path dir) throws IOException {
        copyPrompts(dir);
        replaceIn(dir.resolve("sentence.yml"), "  zero: [", "  zeroo: [");

        assertThatThrownBy(() -> PromptTemplates.load(dir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("zeroo");
    }

    // ---- sentence

    @Test
    void sentence_방향_문장은_마침표를_떼고_넣는다() {
        List<Message> m = builder.sentence(new EngineContext("시험 페이지", List.of()),
                item("평균 점수", "평균 점수가 이전보다 앞섭니다.", "sufficient"));

        assertThat(m).extracting(Message::role).containsExactly("system", "user");
        assertThat(m.get(1).content())
                .contains("지표: 평균 점수")
                .contains("방향: 평균 점수가 이전보다 앞섭니다\n")
                .contains("예시: 평균 점수가 이전보다 앞섭니다.")
                .doesNotContain("앞섭니다..");
        assertThat(m.get(0).content()).startsWith("시험 페이지에 붙는");
        assertClean(m);
    }

    @Test
    void sentence_규칙이_없으면_그_줄이_없고_있으면_한_줄에_하나() {
        Item none = item("평균 점수", "뜻 문장", "평균 점수가 높은 편입니다", Degree.MID, "sufficient", List.of());
        Item two = item("평균 점수", "뜻 문장", "평균 점수가 높은 편입니다", Degree.MID, "sufficient",
                List.of("비교 기준은 이전 기록입니다.", " "));
        EngineContext context = new EngineContext("시험 페이지", List.of("다른 사람과 비교하지 마세요."));

        List<Message> without = builder.sentence(new EngineContext("시험 페이지", null), none);
        List<Message> with = builder.sentence(context, two);

        int base = lines(without.get(0)).size();
        assertThat(lines(with.get(0))).contains("- 비교 기준은 이전 기록입니다.", "- 다른 사람과 비교하지 마세요.");
        assertThat(lines(with.get(0))).hasSize(base + 2);
        assertClean(without);
        assertClean(with);
    }

    @Test
    void sentence_신뢰도가_insufficient일_때만_단서_줄이_들어간다() {
        String rule = templates.get(TemplateKind.SENTENCE).reliabilityRules().get("insufficient");

        List<Message> sufficient = builder.sentence(null, item("평균 점수", "평균 점수가 높은 편입니다", "sufficient"));
        List<Message> insufficient = builder.sentence(null, item("평균 점수", "평균 점수가 높은 편입니다", "insufficient"));

        assertThat(sufficient.get(0).content()).doesNotContain(rule);
        assertThat(insufficient.get(0).content()).contains(rule);
        assertThat(lines(insufficient.get(0))).hasSize(lines(sufficient.get(0)).size() + 1);
        assertClean(sufficient);
        assertClean(insufficient);
    }

    @Test
    void sentence_강도에_맞는_규칙이_들어간다() {
        Template t = templates.get(TemplateKind.SENTENCE);
        for (Degree degree : Degree.values()) {
            String rule = t.degreeRules().get(degree.name().toLowerCase());
            List<Message> m = builder.sentence(null,
                    item("평균 점수", "뜻 문장", "평균 점수가 높은 편입니다", degree, "sufficient", List.of()));
            assertThat(m.get(0).content()).contains(rule);
        }
    }

    @Test
    void sentence_문맥_이름이_비면_이_페이지_뜻이_비면_그_줄이_없다() {
        List<Message> m = builder.sentence(new EngineContext(" ", null),
                item("평균 점수", "", "평균 점수가 높은 편입니다", Degree.MID, "sufficient", null));

        assertThat(m.get(0).content()).startsWith("이 페이지에 붙는");
        assertThat(lines(m.get(1))).noneMatch(l -> l.startsWith("뜻:"));
        assertClean(m);
    }

    // ---- summary

    @Test
    void summary_항목은_입력_순서대로_한_줄씩() {
        List<Item> items = List.of(
                item("평균 점수", "평균 점수가 높은 편입니다.", "sufficient"),
                item("응답 속도", "응답 속도가 빠른 편입니다", "sufficient"),
                item("처리량", "처리량이 이전과 같은 수준입니다", "sufficient"));

        List<Message> m = builder.summary(new EngineContext("시험 페이지", null), items);

        assertThat(lines(m.get(1))).containsSubsequence(
                "- 평균 점수: 방향: 평균 점수가 높은 편입니다",
                "- 응답 속도: 방향: 응답 속도가 빠른 편입니다",
                "- 처리량: 방향: 처리량이 이전과 같은 수준입니다");
        String rule = templates.get(TemplateKind.SUMMARY).reliabilityRules().get("insufficient");
        assertThat(m.get(0).content()).doesNotContain(rule);
        assertClean(m);
    }

    @Test
    void summary_하나라도_insufficient면_단서_줄이_들어간다() {
        List<Item> items = List.of(
                item("평균 점수", "평균 점수가 높은 편입니다", "sufficient"),
                item("응답 속도", "응답 속도가 빠른 편입니다", "insufficient"));

        List<Message> m = builder.summary(null, items);

        String rule = templates.get(TemplateKind.SUMMARY).reliabilityRules().get("insufficient");
        assertThat(m.get(0).content()).contains(rule);
        assertClean(m);
    }

    // ---- section

    @Test
    void section_설명이_없으면_그_줄이_없고_있으면_있다() {
        List<Item> items = List.of(item("평균 점수", "평균 점수가 높은 편입니다.", "sufficient"));

        List<Message> without = builder.section(null, new Section("s1", "처리 성능", null), items);
        List<Message> with = builder.section(null, new Section("s1", "처리 성능", "요청을 처리하는 힘을 봅니다."), items);

        assertThat(lines(with.get(0))).contains("요청을 처리하는 힘을 봅니다.");
        assertThat(lines(with.get(0))).hasSize(lines(without.get(0)).size() + 1);
        assertThat(lines(with.get(1))).containsExactly("챕터: 처리 성능", "평균 점수가 높은 편입니다 (+12.3%).");
        assertClean(without);
        assertClean(with);
    }

    @Test
    void section_항목마다_예시_문장_한_줄_이름표는_없다() {
        List<Item> items = List.of(
                item("평균 점수", "평균 점수가 높은 편입니다.", "sufficient"),
                item("응답 속도", "응답 속도가 빠른 편입니다", "sufficient"));

        List<Message> m = builder.section(new EngineContext("시험 페이지", null), new Section("s1", "처리 성능", null), items);

        // 방향 문장 끝 마침표는 떼고, 값 괄호 뒤에 틀이 마침표를 붙인다
        assertThat(lines(m.get(1))).containsExactly(
                "챕터: 처리 성능",
                "평균 점수가 높은 편입니다 (+12.3%).",
                "응답 속도가 빠른 편입니다 (+12.3%).");
        // 12/6 실제 AI가 그대로 베껴 쓴 이름표("값 …", "방향: …")는 더 넣지 않는다
        assertThat(m.get(1).content()).doesNotContain("방향:", "값 ", "- ");
        assertClean(m);
    }

    // ---- 잘못된 틀

    @Test
    void 틀에_모르는_칸이_있으면_조립할_때_IllegalStateException(@TempDir Path dir) throws IOException {
        copyPrompts(dir);
        replaceIn(dir.resolve("sentence.yml"), "  - 이 지표 하나만 씁니다.", "  - {{nothing}} 이 지표 하나만 씁니다.");
        PromptBuilder broken = new PromptBuilder(PromptTemplates.load(dir));

        assertThatThrownBy(() -> broken.sentence(null, item("평균 점수", "평균 점수가 높은 편입니다", "sufficient")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nothing");
    }

    @Test
    void 요청_값에_중괄호가_있어도_틀_오류가_아니다() {
        List<Message> m = builder.sentence(null, item("평균 {{점수}}", "평균 점수가 높은 편입니다", "sufficient"));

        assertThat(m.get(1).content()).contains("지표: 평균 {{점수}}");
    }

    private static void copyPrompts(Path dir) throws IOException {
        for (String name : List.of("sentence.yml", "summary.yml", "section.yml")) {
            Files.copy(PROMPTS.resolve(name), dir.resolve(name));
        }
    }

    private static void replaceIn(Path file, String from, String to) throws IOException {
        String s = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(s).as(file + " 에 바꿀 글자가 있어야 함").contains(from);
        Files.writeString(file, s.replace(from, to), StandardCharsets.UTF_8);
    }
}
