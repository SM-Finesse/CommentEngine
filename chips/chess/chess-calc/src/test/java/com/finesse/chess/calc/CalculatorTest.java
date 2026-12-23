package com.finesse.chess.calc;

import static com.finesse.chess.calc.Games.MIN;
import static com.finesse.chess.calc.Games.ME;
import static com.finesse.chess.calc.Games.T0;
import static com.finesse.chess.calc.Games.an;
import static com.finesse.chess.calc.Games.game;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.finesse.chess.calc.calculator.AfterLossCalculator;
import com.finesse.chess.calc.calculator.ClockCalculator;
import com.finesse.chess.calc.calculator.ComebackCalculator;
import com.finesse.chess.calc.calculator.EngineDeltaCalculator;
import com.finesse.chess.calc.calculator.OpeningCalculator;
import com.finesse.chess.calc.calculator.RatingTrendCalculator;
import com.finesse.chess.calc.calculator.RecentFormCalculator;
import com.finesse.chess.calc.calculator.ResultSummaryCalculator;
import com.finesse.chess.calc.calculator.StrengthSplitCalculator;
import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results;
import com.finesse.chess.calc.preprocess.GameNormalizer;
import com.finesse.chess.calc.preprocess.OpponentPseudonymizer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 손계산 기대값 시험 (설계서 10장) */
class CalculatorTest {

    static final double EPS = 1e-9;

    /** 주어진 순서(최신순)로 본인 기준 기록을 만든다 */
    static List<GameRecord> records(List<LichessGame> newestFirst) {
        OpponentPseudonymizer p = new OpponentPseudonymizer();
        return newestFirst.stream().map(g -> GameNormalizer.normalize(g, ME, p)).toList();
    }

    @Test
    void 결과_요약과_색별_점수율과_시간패_비율() {
        List<GameRecord> r = records(List.of(
                game().win().build(),
                game().draw().build(),
                game().black().loss().status("outoftime").build(),
                game().black().loss().build(),
                game().black().win().build()));
        Results.ResultSummary s = ResultSummaryCalculator.calculate(r);
        assertThat(s.games()).isEqualTo(5);
        assertThat(s.wins()).isEqualTo(2);
        assertThat(s.draws()).isEqualTo(1);
        assertThat(s.losses()).isEqualTo(2);
        assertThat(s.scoreRate()).isCloseTo(2.5 / 5, within(EPS));
        assertThat(s.whiteScoreRate()).isCloseTo(0.75, within(EPS));
        assertThat(s.blackScoreRate()).isCloseTo(1.0 / 3, within(EPS));
        assertThat(s.flagLossRate()).isCloseTo(0.5, within(EPS));
        // 백 2판이라 3판 기준이면 null, 2판 기준이면 0.75 − 1/3
        assertThat(ResultSummaryCalculator.colorSplit(s, 3)).isNull();
        assertThat(ResultSummaryCalculator.colorSplit(s, 2)).isCloseTo(0.75 - 1.0 / 3, within(EPS));
    }

    @Test
    void 패배가_없으면_시간패_비율은_null_한_색만_두면_그_색만_값() {
        Results.ResultSummary s = ResultSummaryCalculator.calculate(records(List.of(game().win().build())));
        assertThat(s.flagLossRate()).isNull();
        assertThat(s.blackScoreRate()).isNull();
    }

    @Test
    void 레이팅_추이는_최근_N판_평균에서_전체_평균을_뺀다() {
        // 10판: 최신 1600·1590·1580, 그 밖 1500 → N = clamp(ceil(3), 3, 30) = 3
        List<LichessGame> gs = new ArrayList<>();
        int[] ratings = {1600, 1590, 1580, 1500, 1500, 1500, 1500, 1500, 1500, 1500};
        for (int i = 0; i < ratings.length; i++) {
            gs.add(game().id("g" + i).ratings(ratings[i], 1500).at(T0 - i * MIN).build());
        }
        Results.RatingTrend t = RatingTrendCalculator.calculate(records(gs), 0.3, 1610);
        assertThat(t.window()).isEqualTo(3);
        assertThat(t.ratingTrendDelta()).isCloseTo(1590 - 15270 / 10.0, within(EPS));
        assertThat(t.series().getFirst().rating()).isEqualTo(1505); // 가장 오래된 게임, 게임 후 = 1500 + 5
        assertThat(t.series().getLast().rating()).isEqualTo(1605);
        assertThat(t.currentRating()).isEqualTo(1610);
    }

    @Test
    void 최근_폼은_최신순_결과와_전체_대비_증감() {
        List<GameRecord> r = records(List.of(game().win().build(), game().loss().build(), game().draw().build()));
        Results.RecentForm f = RecentFormCalculator.calculate(r, 0.3);
        assertThat(f.results()).containsExactly("W", "L", "D");
        assertThat(f.scoreRate()).isCloseTo(0.5, within(EPS));
        assertThat(f.scoreRateChange()).isCloseTo(0.0, within(EPS));
        // 3판이면 N = 3 → 나머지가 없어 변화율은 null
        assertThat(f.profileWindowDelta().ratingChangePct()).isNull();
    }

    @Test
    void 엔진_지표는_양쪽_값이_있는_게임만_쓰고_4판이면_null_5판이면_값() {
        List<LichessGame> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            four.add(game().analysis(an(90, 20, 0), an(80, 40, 2)).build());
        }
        four.add(game().build()); // 분석 없음
        Results.EngineDeltas d4 = EngineDeltaCalculator.calculate(records(four), 5);
        assertThat(d4.analysedGames()).isEqualTo(4);
        assertThat(d4.accuracy().delta()).isNull();
        assertThat(d4.accuracy().games()).isEqualTo(4);

        List<LichessGame> five = new ArrayList<>(four);
        five.add(game().analysis(an(70, 50, 3), an(80, 30, 1)).build());
        Results.EngineDeltas d5 = EngineDeltaCalculator.calculate(records(five), 5);
        // 정확도 본인 (90×4 + 70)/5 = 86, 상대 80 → +6
        assertThat(d5.accuracy().delta()).isCloseTo(6.0, within(EPS));
        assertThat(d5.accuracy().mine()).isCloseTo(86.0, within(EPS));
        // 손실: 상대 − 본인 = (40×4+30)/5 − (20×4+50)/5 = 38 − 26 = +12
        assertThat(d5.acpl().delta()).isCloseTo(12.0, within(EPS));
        // 블런더: 상대 (2×4+1)/5 = 1.8, 본인 3/5 = 0.6 → +1.2
        assertThat(d5.blunders().delta()).isCloseTo(1.2, within(EPS));
        // 국면 값이 없으면 국면 지표만 null
        assertThat(d5.endgameAccuracy().delta()).isNull();
    }

    @Test
    void 국면_정확도는_그_국면이_양쪽에_있는_게임만() {
        List<LichessGame> gs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            gs.add(game().analysis(an(80, 30, 1, 90, 80, i < 2 ? 70 : null), an(80, 30, 1, 85, 82, 60)).build());
        }
        Results.EngineDeltas d = EngineDeltaCalculator.calculate(records(gs), 5);
        assertThat(d.openingAccuracy().delta()).isCloseTo(5.0, within(EPS));
        assertThat(d.middlegameAccuracy().delta()).isCloseTo(-2.0, within(EPS));
        assertThat(d.endgameAccuracy().games()).isEqualTo(2);
        assertThat(d.endgameAccuracy().delta()).isNull();
    }

    @Test
    void 상대_강도_분위는_나머지를_Q5부터_한_판씩_채운다() {
        // 7판: 레이팅 차 +300 +200 +100 0 −100 −200 −300 → 크기 1,1,1,2,2
        int[] diffs = {300, 200, 100, 0, -100, -200, -300};
        boolean[] wins = {true, true, false, true, false, true, false};
        List<LichessGame> gs = new ArrayList<>();
        for (int i = 0; i < diffs.length; i++) {
            Games.G g = game().id("g" + i).ratings(1500, 1500 - diffs[i]).at(T0 - i * MIN);
            gs.add((wins[i] ? g.win() : g.loss()).build());
        }
        Results.StrengthSplit s = StrengthSplitCalculator.calculate(records(gs));
        assertThat(s.quintiles()).extracting(Results.Quintile::games).containsExactly(1, 1, 1, 2, 2);
        // Q1 = +300(승) → 1.0, Q5 = −200(승)·−300(패) → 0.5
        assertThat(s.strengthSplit()).isCloseTo(-0.5, within(EPS));
        assertThat(StrengthSplitCalculator.calculate(records(gs.subList(0, 4))).strengthSplit()).isNull();
    }

    @Test
    void 역전은_10ply_뒤만_보고_마이너스_200은_기회에_들어간다() {
        Integer[] before = new Integer[12];
        java.util.Arrays.fill(before, 0);
        before[9] = -500;   // 10번째 ply — 보지 않음
        before[10] = -200;  // 11번째 ply — 경계값, 역전 기회
        LichessGame comeback = game().win().evals(before).build();

        Integer[] ahead = new Integer[12];
        java.util.Arrays.fill(ahead, 0);
        ahead[11] = 250;
        LichessGame thrown = game().loss().evals(ahead).build();

        Integer[] small = new Integer[12];
        java.util.Arrays.fill(small, 0);
        small[11] = -199;
        LichessGame notQuite = game().loss().evals(small).build();

        Integer[] drawn = new Integer[12];
        java.util.Arrays.fill(drawn, 0);
        drawn[11] = -300;
        LichessGame drawnBack = game().draw().evals(drawn).build();

        Results.Comeback c = ComebackCalculator.calculate(records(List.of(comeback, thrown, notQuite, drawnBack, game().build())), 200, 10);
        assertThat(c.games()).isEqualTo(4);
        assertThat(c.opportunities()).isEqualTo(2);
        assertThat(c.won()).isEqualTo(1);
        assertThat(c.draws()).isEqualTo(1);
        assertThat(c.againstOpportunities()).isEqualTo(1);
        assertThat(c.againstLost()).isEqualTo(1);
        assertThat(c.deltaComeback()).isCloseTo(0.5 - 1.0, within(EPS));
    }

    @Test
    void 흑으로_둔_게임의_메이트_평가도_본인_기준으로_본다() {
        List<LichessGame.Eval> evals = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            evals.add(new LichessGame.Eval(0, null));
        }
        evals.add(new LichessGame.Eval(null, 4)); // 백이 메이트 = 흑인 본인에게 −1000
        Results.Comeback c = ComebackCalculator.calculate(records(List.of(game().black().win().evalList(evals).build())), 200, 10);
        assertThat(c.opportunities()).isEqualTo(1);
        assertThat(c.againstOpportunities()).isZero();
        assertThat(c.deltaComeback()).isNull();
    }

    @Test
    void 시간_지표는_각자_첫_수를_빼고_increment_0도_계산한다() {
        // T = 100초. 백(본인) 남은 시간 100 → 90 → 70, 흑 100 → 95 → 50 (센티초 ×100)
        List<LichessGame> gs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            gs.add(game().clock(100, 0, 100, 10000, 10000, 9000, 9500, 700, 5000).build());
        }
        Results.ClockStats c = ClockCalculator.calculate(records(gs), 0.1, 5);
        // (7 − 50) / 100 = −0.43
        assertThat(c.deltaClockEnd()).isCloseTo(-0.43, within(EPS));
        // 7초 < 10초 → 시간 부족
        assertThat(c.timeTroubleRate()).isCloseTo(1.0, within(EPS));
        // 본인 수 사용 시간: (100 − 90), (90 − 7) → 평균 46.5
        assertThat(c.avgMoveTime()).isCloseTo(46.5, within(EPS));
        assertThat(ClockCalculator.calculate(records(gs.subList(0, 4)), 0.1, 5).deltaClockEnd()).isNull();
    }

    @Test
    void 패배_직후는_같은_세션의_다음_게임만_센다() {
        // 오래된 순: L(0분) → W(10분, 같은 세션) → L(20분) → D(30분) → L(40분) → W(2시간 뒤, 새 세션)
        List<LichessGame> oldestFirst = List.of(
                game().id("a").loss().at(T0).ended(T0 + 5 * MIN).build(),
                game().id("b").win().at(T0 + 10 * MIN).ended(T0 + 15 * MIN).build(),
                game().id("c").loss().at(T0 + 20 * MIN).ended(T0 + 25 * MIN).build(),
                game().id("d").draw().at(T0 + 30 * MIN).ended(T0 + 35 * MIN).build(),
                game().id("e").loss().at(T0 + 40 * MIN).ended(T0 + 45 * MIN).build(),
                game().id("f").win().at(T0 + 120 * MIN).build());
        List<GameRecord> r = records(oldestFirst.reversed());
        Results.AfterLoss small = AfterLossCalculator.calculate(r, 30, 5);
        assertThat(small.games()).isEqualTo(2);
        assertThat(small.afterLossDelta()).isNull();
        Results.AfterLoss a = AfterLossCalculator.calculate(r, 30, 2);
        // 패배 직후: b(승), d(무) → 0.75, 전체 (1 + 0.5 + 1)/6
        assertThat(a.afterLossDelta()).isCloseTo(0.75 - 2.5 / 6, within(EPS));
    }

    @Test
    void 오프닝은_색별_3판_이상_계열만_상위_3개() {
        List<LichessGame> gs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            gs.add(game().opening("Sicilian Defense: Najdorf Variation", i == 0 ? "B91" : "B90").build());
        }
        for (int i = 0; i < 3; i++) {
            gs.add(game().loss().opening("Italian Game", "C50").build());
        }
        gs.add(game().opening("French Defense", "C00").build());
        gs.add(game().black().opening("Caro-Kann Defense", "B12").build());
        Results.Openings o = OpeningCalculator.calculate(records(gs));
        assertThat(o.white()).extracting(Results.OpeningStat::family).containsExactly("Sicilian Defense", "Italian Game");
        assertThat(o.white().getFirst().eco()).isEqualTo("B90");
        assertThat(o.white().get(1).scoreRate()).isZero();
        assertThat(o.black()).isEmpty();
    }
}
