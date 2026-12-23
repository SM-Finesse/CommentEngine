package com.finesse.chess.calc;

import static com.finesse.chess.calc.Games.ME;
import static com.finesse.chess.calc.Games.game;
import static org.assertj.core.api.Assertions.assertThat;

import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.domain.ExcludeReason;
import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.preprocess.GameFilter;
import com.finesse.chess.calc.preprocess.GameNormalizer;
import com.finesse.chess.calc.preprocess.OpponentPseudonymizer;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreprocessTest {

    @Test
    void 제외_사유를_표_순서대로_하나만_센다() {
        assertThat(GameFilter.reason(game().variant("chess960").build(), ME)).contains(ExcludeReason.NOT_STANDARD);
        assertThat(GameFilter.reason(game().casual().build(), ME)).contains(ExcludeReason.NOT_STANDARD);
        assertThat(GameFilter.reason(game().status("aborted").build(), ME)).contains(ExcludeReason.NOT_FINISHED);
        assertThat(GameFilter.reason(game().status("cheat").build(), ME)).contains(ExcludeReason.CHEAT);
        assertThat(GameFilter.reason(game().plies(3).build(), ME)).contains(ExcludeReason.TOO_SHORT);
        assertThat(GameFilter.reason(game().plies(4).build(), ME)).isEmpty();
        assertThat(GameFilter.reason(game().build(), "someone_else")).contains(ExcludeReason.NOT_MINE);
        assertThat(GameFilter.reason(game().ai().build(), ME)).contains(ExcludeReason.AI_OPPONENT);
        assertThat(GameFilter.reason(game().ratings(1500, null).build(), ME)).contains(ExcludeReason.NO_RATING);
        // 둘 다 걸리면 앞 사유 (변형 + 짧음 → NOT_STANDARD)
        assertThat(GameFilter.reason(game().variant("atomic").plies(2).build(), ME)).contains(ExcludeReason.NOT_STANDARD);
    }

    @Test
    void 본인이_흑이면_평가값_부호를_바꾸고_메이트는_천센티폰() {
        LichessGame g = game().black().evalList(List.of(
                new LichessGame.Eval(30, null), new LichessGame.Eval(null, 3), new LichessGame.Eval(null, -2),
                new LichessGame.Eval(null, null))).build();
        GameRecord r = GameNormalizer.normalize(g, ME, new OpponentPseudonymizer());
        assertThat(r.color()).isEqualTo(GameRecord.Color.BLACK);
        assertThat(r.myEvals()).containsExactly(-30, -1000, 1000, null);
    }

    @Test
    void 시계는_짝수가_백_홀수가_흑이고_결과와_계열을_채운다() {
        LichessGame g = game().black().loss().clock(180, 2, 260, 18000, 18000, 17500, 17000, 16000)
                .opening("Queen's Gambit Declined: Exchange Variation", "D35").build();
        GameRecord r = GameNormalizer.normalize(g, ME, new OpponentPseudonymizer());
        assertThat(r.oppClocks()).containsExactly(18000, 17500, 16000);
        assertThat(r.myClocks()).containsExactly(18000, 17000);
        assertThat(r.result()).isEqualTo(GameRecord.Result.LOSS);
        assertThat(r.score()).isZero();
        assertThat(r.openingFamily()).isEqualTo("Queen's Gambit Declined");
        assertThat(r.plies()).isEqualTo(20);
        assertThat(r.ratingAfter()).isEqualTo(1505);
    }

    @Test
    void 승자가_없으면_무승부() {
        GameRecord r = GameNormalizer.normalize(game().draw().build(), ME, new OpponentPseudonymizer());
        assertThat(r.result()).isEqualTo(GameRecord.Result.DRAW);
        assertThat(r.score()).isEqualTo(0.5);
    }

    @Test
    void 가명은_처음_만난_순서로_매기고_Z_다음은_AA() {
        OpponentPseudonymizer p = new OpponentPseudonymizer();
        assertThat(p.pseudonym("opp9")).isEqualTo("Player_A");
        assertThat(p.pseudonym("opp3")).isEqualTo("Player_B");
        assertThat(p.pseudonym("OPP9")).isEqualTo("Player_A");
        for (int i = 0; i < 24; i++) {
            p.pseudonym("x" + i);
        }
        assertThat(p.pseudonym("next")).isEqualTo("Player_AA");
        assertThat(OpponentPseudonymizer.mask("abcdef")).isEqualTo("ab**ef");
        assertThat(OpponentPseudonymizer.mask("ab")).isEqualTo("*b");
    }
}
