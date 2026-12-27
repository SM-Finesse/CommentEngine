package com.commentengine.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.commentengine.api.Degree;
import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.ItemValue;
import com.commentengine.api.Section;
import com.commentengine.engine.check.CheckCode;
import com.commentengine.engine.check.CheckSettings;
import com.commentengine.engine.check.SentenceChecker;
import com.commentengine.engine.prompt.PromptBuilder;
import com.commentengine.engine.prompt.PromptTemplates;
import com.commentengine.engine.check.TemplateKind;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** C7 다중 값 항목: 레포 section 틀로 조립하고, NUMBER · CHARSET 검사가 값마다의 인용을 받는지 */
class MultiValueTest {

    private static final Item MULTI = new Item("playstyle", "플레이스타일 성향", "성향 값 차이",
            null, "방향이 같은 성향끼리 묶어 씁니다", Degree.MID, "sufficient", List.of(), List.of(),
            List.of(new ItemValue("Opener 성향", "+0.08", "상대보다 조금 짙지만 차이는 크지 않습니다."),
                    new ItemValue("Stride 성향", "-0.20", "상대보다 옅게 나타납니다.")));
    private static final Item SINGLE = new Item("attack", "블록당 공격력", "블록 1개당 공격량",
            "+0.05", "상대보다 높습니다.", Degree.MID, "sufficient", List.of(), List.of());

    private final PromptBuilder builder = new PromptBuilder(PromptTemplates.load(Path.of("../../config-repo/prompts")));
    private final SentenceChecker checker = new SentenceChecker(new CheckSettings(10, 400, Map.of(), List.of()));

    @Test
    void 다중_값_항목은_값마다_한_줄_값_하나_항목은_예전과_같은_줄() {
        String user = builder.section(new EngineContext("p", List.of()), new Section("playstyle", "플레이스타일", ""),
                List.of(MULTI, SINGLE)).get(1).content();

        assertThat(user).contains("방향이 같은 성향끼리 묶어 씁니다.\n"
                + "- Opener 성향 (+0.08): 상대보다 조금 짙지만 차이는 크지 않습니다.\n"
                + "- Stride 성향 (-0.20): 상대보다 옅게 나타납니다.");
        assertThat(user).contains("상대보다 높습니다 (+0.05).");
        assertThat(user).doesNotContain("()");
    }

    @Test
    void 값마다의_괄호_인용은_통과하고_목록에_없는_숫자는_실패() {
        String ok = "Opener 성향(+0.08)은 조금 짙지만 차이는 크지 않고, Stride 성향(-0.20)은 옅게 나타납니다.";
        assertThat(checker.check(ok, List.of(MULTI, SINGLE), TemplateKind.SECTION).failedCodes())
                .doesNotContain(CheckCode.NUMBER, CheckCode.CHARSET);

        String wrong = "Opener 성향(+0.09)은 조금 짙게 나타납니다.";
        assertThat(checker.check(wrong, List.of(MULTI), TemplateKind.SECTION).failedCodes())
                .contains(CheckCode.NUMBER);
    }
}
