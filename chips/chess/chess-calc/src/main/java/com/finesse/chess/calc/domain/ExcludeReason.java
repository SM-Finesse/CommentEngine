package com.finesse.chess.calc.domain;

/** 정제에서 뺀 사유 (설계서 4.1절). NOT_MINE은 설계서에 없던 방어용 — 본인이 두지 않은 게임 */
public enum ExcludeReason {
    NOT_STANDARD,
    NOT_FINISHED,
    CHEAT,
    TOO_SHORT,
    NOT_MINE,
    AI_OPPONENT,
    NO_RATING
}
