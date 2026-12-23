package com.finesse.chess.api;

/** comment-engine에 닿지 않음 — 다시 시도(1번)와 회로 차단기가 모두 세는 실패 (테트리스 칩과 같음) */
public class EngineUnreachableException extends RuntimeException {
    public EngineUnreachableException(Throwable cause) {
        super("comment-engine에 닿지 않음: " + cause.getMessage(), cause);
    }
}
