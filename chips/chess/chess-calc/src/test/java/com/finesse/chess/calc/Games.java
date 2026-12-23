package com.finesse.chess.calc;

import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.collector.LichessUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 시험용 게임 만들기. 본인은 "me", 상대 id는 가명 그대로(opp1 …) — 실제 닉네임은 쓰지 않는다 */
public final class Games {

    public static final String ME = "me";
    public static final long T0 = 1_700_000_000_000L;
    public static final long MIN = 60_000L;

    private Games() {
    }

    /** 빌더 — 기본은 본인 백, 1500 대 1500, 승, 20 ply, 분석·시계 없음 */
    public static final class G {
        String id = "g";
        String variant = "standard";
        boolean rated = true;
        String status = "resign";
        String winner = "white";
        boolean white = true;
        String opp = "opp1";
        Integer myRating = 1500;
        Integer oppRating = 1500;
        Integer myDiff = 5;
        long createdAt = T0;
        Long lastMoveAt = null;
        int plies = 20;
        LichessGame.Analysis myAnalysis;
        LichessGame.Analysis oppAnalysis;
        List<LichessGame.Eval> evals;
        LichessGame.Clock clock;
        List<Integer> clocks;
        String opening = "Sicilian Defense: Najdorf Variation";
        String eco = "B90";
        Integer aiLevel;

        public G id(String v) { id = v; return this; }
        public G black() { white = false; return this; }
        public G win() { winner = white ? "white" : "black"; return this; }
        public G loss() { winner = white ? "black" : "white"; return this; }
        public G draw() { winner = null; status = "draw"; return this; }
        public G status(String v) { status = v; return this; }
        public G variant(String v) { variant = v; return this; }
        public G casual() { rated = false; return this; }
        public G opp(String v) { opp = v; return this; }
        public G ai() { opp = null; aiLevel = 3; return this; }
        public G ratings(Integer mine, Integer theirs) { myRating = mine; oppRating = theirs; return this; }
        public G at(long ms) { createdAt = ms; return this; }
        public G ended(long ms) { lastMoveAt = ms; return this; }
        public G plies(int v) { plies = v; return this; }
        public G analysis(LichessGame.Analysis mine, LichessGame.Analysis theirs) { myAnalysis = mine; oppAnalysis = theirs; return this; }
        public G evals(Integer... whiteCp) {
            evals = new ArrayList<>();
            for (Integer cp : whiteCp) {
                evals.add(new LichessGame.Eval(cp, null));
            }
            return this;
        }
        public G evalList(List<LichessGame.Eval> v) { evals = v; return this; }
        public G clock(int initial, int inc, int total, Integer... cs) { clock = new LichessGame.Clock(initial, inc, total); clocks = List.of(cs); return this; }
        public G opening(String name, String code) { opening = name; eco = code; return this; }

        public LichessGame build() {
            LichessGame.Player me = new LichessGame.Player(new LichessGame.User(ME), myRating, myDiff, false, null, myAnalysis);
            LichessGame.Player other = new LichessGame.Player(opp == null ? null : new LichessGame.User(opp), oppRating, -myDiff,
                    false, aiLevel, oppAnalysis);
            LichessGame.Players players = white ? new LichessGame.Players(me, other) : new LichessGame.Players(other, me);
            String moves = String.join(" ", java.util.Collections.nCopies(plies, "e4"));
            return new LichessGame(id, rated, variant, "blitz", "blitz", createdAt,
                    lastMoveAt == null ? createdAt + 5 * MIN : lastMoveAt, status, winner, players,
                    opening == null ? null : new LichessGame.Opening(eco, opening, 4), moves, clock, clocks, evals, null);
        }
    }

    public static G game() {
        return new G();
    }

    public static LichessGame.Analysis an(int accuracy, int acpl, int blunder) {
        return new LichessGame.Analysis(1, 1, blunder, acpl, accuracy, null);
    }

    public static LichessGame.Analysis an(int accuracy, int acpl, int blunder, Integer open, Integer mid, Integer end) {
        return new LichessGame.Analysis(1, 1, blunder, acpl, accuracy, new LichessGame.Phases(open, mid, end));
    }

    public static LichessUser user(int blitzGames) {
        return new LichessUser(ME, false, false, Map.of(
                "blitz", new LichessUser.Perf(blitzGames, 1600, 60, 10, false),
                "bullet", new LichessUser.Perf(3, 1400, 80, 0, false)));
    }
}
