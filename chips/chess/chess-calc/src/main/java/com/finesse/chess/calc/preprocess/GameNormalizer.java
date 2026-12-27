package com.finesse.chess.calc.preprocess;

import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.PlayerAnalysis;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 본인 기준 변환 (설계서 4.2절). {@link GameFilter}를 통과한 게임만 넣는다.
 * <ul>
 *   <li>평가값은 백 기준이라 본인이 흑이면 부호를 바꾼다. mate는 ±1000센티폰(양수 = 백이 메이트)</li>
 *   <li>clocks[]는 짝수 인덱스가 백, 홀수가 흑</li>
 * </ul>
 */
public final class GameNormalizer {

    static final int MATE_CP = 1000;

    private GameNormalizer() {
    }

    public static GameRecord normalize(LichessGame g, String me, OpponentPseudonymizer pseudonyms) {
        String id = me.toLowerCase(Locale.ROOT);
        boolean white = GameFilter.isUser(g.players().white(), id);
        GameRecord.Color color = white ? GameRecord.Color.WHITE : GameRecord.Color.BLACK;
        LichessGame.Player mine = white ? g.players().white() : g.players().black();
        LichessGame.Player opp = white ? g.players().black() : g.players().white();

        GameRecord.Result result;
        if (g.winner() == null) {
            result = GameRecord.Result.DRAW;
        } else {
            result = g.winner().equals(white ? "white" : "black") ? GameRecord.Result.WIN : GameRecord.Result.LOSS;
        }
        double score = switch (result) {
            case WIN -> 1.0;
            case DRAW -> 0.5;
            case LOSS -> 0.0;
        };

        LichessGame.Clock clock = g.clock();
        List<Integer> mineClocks = new ArrayList<>();
        List<Integer> oppClocks = new ArrayList<>();
        if (g.clocks() != null) {
            for (int i = 0; i < g.clocks().size(); i++) {
                boolean whiteMove = i % 2 == 0;
                (whiteMove == white ? mineClocks : oppClocks).add(g.clocks().get(i));
            }
        }

        String openingName = g.opening() == null ? null : g.opening().name();
        long played = g.createdAt();
        return new GameRecord(
                g.id(),
                played,
                g.lastMoveAt() == null ? played : g.lastMoveAt(),
                g.perf() != null ? g.perf() : g.speed(),
                g.status(),
                color,
                result,
                score,
                mine.rating(),
                opp.rating(),
                mine.ratingDiff(),
                Boolean.TRUE.equals(opp.provisional()),
                pseudonyms.pseudonym(opp.user().id()),
                plies(g.moves()),
                analysis(mine.analysis()),
                analysis(opp.analysis()),
                evals(g.analysis(), white),
                clock == null ? null : clock.initial(),
                clock == null ? null : clock.increment(),
                clock == null ? null : clock.totalTime(),
                mineClocks,
                oppClocks,
                g.opening() == null ? null : g.opening().eco(),
                openingName,
                family(openingName));
    }

    static int plies(String moves) {
        if (moves == null || moves.isBlank()) {
            return 0;
        }
        return moves.trim().split("\\s+").length;
    }

    static PlayerAnalysis analysis(LichessGame.Analysis a) {
        if (a == null) {
            return null;
        }
        LichessGame.Phases p = a.phases();
        return new PlayerAnalysis(a.accuracy(), a.acpl(), a.inaccuracy(), a.mistake(), a.blunder(),
                p == null ? null : p.opening(), p == null ? null : p.middlegame(), p == null ? null : p.endgame());
    }

    /** 백 기준 평가 → 본인 기준 센티폰. 분석이 없으면 null */
    static List<Integer> evals(List<LichessGame.Eval> analysis, boolean white) {
        if (analysis == null || analysis.isEmpty()) {
            return null;
        }
        List<Integer> out = new ArrayList<>(analysis.size());
        for (LichessGame.Eval e : analysis) {
            Integer cp = null;
            if (e != null && e.eval() != null) {
                cp = e.eval();
            } else if (e != null && e.mate() != null && e.mate() != 0) {
                cp = e.mate() > 0 ? MATE_CP : -MATE_CP;
            }
            out.add(cp == null ? null : (white ? cp : -cp));
        }
        return out;
    }

    /** 오프닝 계열 = 이름의 ":" 앞부분 */
    static String family(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        int colon = name.indexOf(':');
        return (colon < 0 ? name : name.substring(0, colon)).trim();
    }
}
