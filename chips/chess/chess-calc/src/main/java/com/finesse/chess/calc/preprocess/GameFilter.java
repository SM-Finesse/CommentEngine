package com.finesse.chess.calc.preprocess;

import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.domain.ExcludeReason;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** 제외 규칙 (설계서 4.1절). 표의 순서대로 보고 처음 걸린 사유 하나만 센다 */
public final class GameFilter {

    static final Set<String> NOT_FINISHED = Set.of("created", "started", "aborted", "noStart", "unknownFinish");
    static final int MIN_PLIES = 4;

    private GameFilter() {
    }

    /** @param me 본인 유저명 (대소문자 무시) */
    public static Optional<ExcludeReason> reason(LichessGame g, String me) {
        if (!"standard".equals(g.variant()) || !Boolean.TRUE.equals(g.rated())) {
            return Optional.of(ExcludeReason.NOT_STANDARD);
        }
        if (g.status() == null || NOT_FINISHED.contains(g.status())) {
            return Optional.of(ExcludeReason.NOT_FINISHED);
        }
        if ("cheat".equals(g.status())) {
            return Optional.of(ExcludeReason.CHEAT);
        }
        if (GameNormalizer.plies(g.moves()) < MIN_PLIES) {
            return Optional.of(ExcludeReason.TOO_SHORT);
        }
        LichessGame.Players p = g.players();
        String id = me.toLowerCase(Locale.ROOT);
        boolean white = p != null && isUser(p.white(), id);
        boolean black = p != null && isUser(p.black(), id);
        if (!white && !black) {
            return Optional.of(ExcludeReason.NOT_MINE);
        }
        LichessGame.Player opp = white ? p.black() : p.white();
        if (opp == null || opp.user() == null || opp.user().id() == null) {
            return Optional.of(ExcludeReason.AI_OPPONENT);
        }
        LichessGame.Player mine = white ? p.white() : p.black();
        if (mine.rating() == null || opp.rating() == null) {
            return Optional.of(ExcludeReason.NO_RATING);
        }
        if (g.createdAt() == null) {
            return Optional.of(ExcludeReason.NOT_FINISHED); // 시각 없는 게임은 정렬·세션을 셀 수 없음 — 끝나지 않은 게임으로 본다
        }
        return Optional.empty();
    }

    static boolean isUser(LichessGame.Player player, String id) {
        return player != null && player.user() != null && id.equalsIgnoreCase(player.user().id());
    }
}
