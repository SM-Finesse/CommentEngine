package com.finesse.chess.api;

/** comment-engine이 읽기 타임아웃 안에 답하지 않음 — 회로는 실패로 세지만 다시 시도는 하지 않는다 (테트리스 칩과 같음) */
public class EngineTimeoutException extends RuntimeException {
    public EngineTimeoutException(Throwable cause) {
        super("comment-engine이 제때 답하지 않음: " + cause.getMessage(), cause);
    }
}
