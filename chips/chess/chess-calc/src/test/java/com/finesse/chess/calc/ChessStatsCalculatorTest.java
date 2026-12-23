package com.finesse.chess.calc;

import static com.finesse.chess.calc.Games.ME;
import static com.finesse.chess.calc.Games.MIN;
import static com.finesse.chess.calc.Games.T0;
import static com.finesse.chess.calc.Games.an;
import static com.finesse.chess.calc.Games.game;
import static com.finesse.chess.calc.Games.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.highlight.HighlightSettings;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChessStatsCalculatorTest {

    final ChessStatsCalculator calc = new ChessStatsCalculator(ChessCalcSettings.defaults(), HighlightSettings.defaults());
    final Instant at = Instant.ofEpochMilli(T0);

    static List<LichessGame> games(int n) {
        List<LichessGame> gs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Games.G g = game().id("g" + i).opp("opp" + (i % 4)).at(T0 - i * 10 * MIN).ended(T0 - i * 10 * MIN + 5 * MIN)
                    .ratings(1500 + i, 1450 + 10 * i).analysis(an(85 - i % 3, 25 + i % 5, i % 2), an(80, 30, 1));
            if (i % 2 == 1) {
                g.black();
            }
            g = switch (i % 3) {
                case 0 -> g.win();
                case 1 -> g.loss();
                default -> g.draw();
            };
            gs.add(g.build());
        }
        return gs;
    }

    @Test
    void 콜드스타트는_누적_기간_정제_세_단계() {
        assertThat(calc.calculate(user(9), games(20), ME, "blitz", at))
                .isInstanceOfSatisfying(ChessAnalysisOutcome.ColdStart.class, c -> assertThat(c.stage()).isEqualTo("ACCUMULATED"));
        assertThat(calc.calculate(user(50), games(9), ME, "blitz", at))
                .isInstanceOfSatisfying(ChessAnalysisOutcome.ColdStart.class, c -> {
                    assertThat(c.stage()).isEqualTo("WINDOW");
                    assertThat(c.recentForm().games()).isEqualTo(9);
                });
        List<LichessGame> mostlyAi = new ArrayList<>(games(5));
        for (int i = 0; i < 6; i++) {
            mostlyAi.add(game().id("ai" + i).ai().build());
        }
        assertThat(calc.calculate(user(50), mostlyAi, ME, "blitz", at))
                .isInstanceOfSatisfying(ChessAnalysisOutcome.ColdStart.class, c -> {
                    assertThat(c.stage()).isEqualTo("CLEANED");
                    assertThat(c.meta().excludedByReason()).containsEntry("AI_OPPONENT", 6);
                });
        assertThat(calc.calculate(user(0), List.of(), ME, null, at)).isInstanceOf(ChessAnalysisOutcome.ColdStart.class);
    }

    @Test
    void 분석_결과는_입력_순서와_상관없이_같다() {
        List<LichessGame> gs = games(30);
        ChessAnalysisOutcome a = calc.calculate(user(50), gs, ME, "blitz", at);
        List<LichessGame> shuffled = new ArrayList<>(gs);
        Collections.shuffle(shuffled, new java.util.Random(7));
        ChessAnalysisOutcome b = calc.calculate(user(50), shuffled, ME, "blitz", at);
        assertThat(a).isInstanceOf(ChessAnalysisOutcome.Analyzed.class).isEqualTo(b);

        ChessStatResult r = ((ChessAnalysisOutcome.Analyzed) a).result();
        assertThat(r.resultSummary().games()).isEqualTo(30);
        assertThat(r.engine().analysedGames()).isEqualTo(30);
        assertThat(r.highlightJudgement().metrics()).hasSize(11);
        assertThat(r.highlightJudgement().picks()).hasSizeBetween(1, 3);
        assertThat(r.sampleGames()).containsEntry("delta_accuracy", 30).hasSize(11);
        assertThat(a.meta().usableGames()).isEqualTo(30);
        assertThat(a.meta().perf()).isEqualTo("blitz");
    }

    @Test
    void 주력_시간_규칙은_누적_판수가_가장_많은_것() {
        assertThat(ChessCalculatorFacade.mainPerf(user(50))).isEqualTo("blitz");
        assertThat(ChessCalculatorFacade.mainPerf(user(2))).isEqualTo("bullet");
        assertThat(ChessCalculatorFacade.mainPerf(new com.finesse.chess.calc.collector.LichessUser(ME, false, false, java.util.Map.of())))
                .isNull();
    }
}
