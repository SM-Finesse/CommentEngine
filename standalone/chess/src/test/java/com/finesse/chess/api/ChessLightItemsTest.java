package com.finesse.chess.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.commentengine.api.Degree;
import com.commentengine.api.Item;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChessLightItemsTest {

    static ChessLightItems.Pick pick(String key, double v, String zone) {
        return new ChessLightItems.Pick(key, v, zone, 30);
    }

    @Test
    void 상태는_반올림한_값의_부호와_영역으로_정한다() {
        assertThat(ChessLightItems.state(pick("delta_accuracy", 6.0, "high"))).isEqualTo("high");
        assertThat(ChessLightItems.state(pick("delta_accuracy", -6.0, "low"))).isEqualTo("low");
        assertThat(ChessLightItems.state(pick("delta_accuracy", 1.0, "normal"))).isEqualTo("mid+");
        assertThat(ChessLightItems.state(pick("strength_split", -0.1, "high"))).isEqualTo("weak-");
        assertThat(ChessLightItems.state(pick("delta_accuracy", 0.04, "normal"))).isEqualTo("zero");
        assertThat(ChessLightItems.state(pick("color_split", 0.0004, "normal"))).isEqualTo("zero");
        assertThat(ChessLightItems.degree("weak-")).isEqualTo(Degree.WEAK);
    }

    @Test
    void 값_표기는_지표마다_자릿수와_단위() {
        assertThat(ChessLightItems.valueText("delta_accuracy", 2.345)).isEqualTo("+2.3%p");
        assertThat(ChessLightItems.valueText("delta_acpl", -12.0)).isEqualTo("-12.0");
        assertThat(ChessLightItems.valueText("delta_blunders", 0.255)).isEqualTo("+0.26");
        assertThat(ChessLightItems.valueText("strength_split", -0.25)).isEqualTo("-25.0%p");
        assertThat(ChessLightItems.valueText("after_loss_delta", 0.0)).isEqualTo("0.0%p");
    }

    @Test
    void 방향_문장에는_숫자와_영어가_없고_모든_후보_상태가_있다() {
        for (String key : ChessLightItems.METRICS.keySet()) {
            for (String s : List.of("high", "low", "mid+", "mid-", "weak+", "weak-", "zero")) {
                String d = ChessLightItems.direction(key, s);
                assertThat(d).isNotBlank().doesNotContainPattern("[0-9A-Za-z.]");
            }
        }
    }

    @Test
    void 신뢰도는_지표에_쓴_판수로() {
        Item enough = ChessLightItems.item(new ChessLightItems.Pick("delta_accuracy", 5, "high", 40), 20);
        Item moderate = ChessLightItems.item(new ChessLightItems.Pick("delta_accuracy", 5, "high", 20), 20);
        Item moderateTop = ChessLightItems.item(new ChessLightItems.Pick("delta_accuracy", 5, "high", 39), 20);
        Item few = ChessLightItems.item(new ChessLightItems.Pick("delta_accuracy", 5, "high", 19), 20);
        assertThat(enough.reliability()).isEqualTo("sufficient");
        assertThat(moderate.reliability()).as("C6: 20~39판").isEqualTo("moderate");
        assertThat(moderateTop.reliability()).isEqualTo("moderate");
        assertThat(few.reliability()).isEqualTo("insufficient");
        assertThat(few.mustNot()).contains("다른 유저");
    }

    @Test
    void 대체_문장은_방향_문장_뒤_괄호에만_숫자() {
        assertThat(ChessLightItems.fallbackSentence(pick("delta_acpl", 12.0, "high")))
                .isEqualTo("수당 평균 손실에서 상대보다 뚜렷하게 앞섭니다 (+12.0).");
    }
}
