package com.finesse.chess.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.finesse.chess.api.ChessLightItems.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

/** C3 방향 반대 말 — 근거표 v4 「반대 말 목록 — 체스 sentence」 */
class OppositeWordsTest {

    static final List<String> STATES = List.of("high", "mid+", "weak+", "zero", "weak-", "mid-", "low");

    @Test
    void 칩이_준_방향_문장은_자기_반대_말에_걸리지_않는다() {
        for (String key : ChessLightItems.METRICS.keySet()) {
            Kind kind = ChessLightItems.METRICS.get(key).kind();
            for (String state : STATES) {
                String direction = ChessLightItems.direction(key, state);
                assertThat(ChessLightItems.mustNot(kind, state))
                        .as("%s %s: %s", key, state, direction)
                        .noneMatch(direction::contains);
            }
        }
    }

    @Test
    void 반대_방향_문장은_걸린다() {
        for (String key : ChessLightItems.METRICS.keySet()) {
            Kind kind = ChessLightItems.METRICS.get(key).kind();
            if (kind == Kind.COLOR || kind == Kind.COMEBACK) {
                continue;
            }
            for (String[] pair : new String[][] {{"high", "low"}, {"mid+", "mid-"}, {"low", "high"}, {"mid-", "mid+"}}) {
                String wrong = ChessLightItems.direction(key, pair[1]);
                assertThat(ChessLightItems.mustNot(kind, pair[0]))
                        .as("%s %s인데 %s", key, pair[0], wrong)
                        .anyMatch(wrong::contains);
            }
        }
    }

    @Test
    void 방향이_없거나_주어로_방향을_나타내는_묶음은_더하지_않는다() {
        assertThat(ChessLightItems.opposite(Kind.RANK, "zero")).isEmpty();
        assertThat(ChessLightItems.opposite(Kind.COLOR, "high")).isEmpty();
        assertThat(ChessLightItems.opposite(Kind.COMEBACK, "low")).isEmpty();
        assertThat(ChessLightItems.mustNot(Kind.RANK, "high")).contains("밀립니다").doesNotContain("앞섭니다");
        assertThat(ChessLightItems.mustNot(Kind.RANK, "low")).contains("앞섭니다").doesNotContain("밀립니다");
    }
}
