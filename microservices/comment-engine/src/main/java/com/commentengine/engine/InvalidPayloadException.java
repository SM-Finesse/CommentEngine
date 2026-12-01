package com.commentengine.engine;

/** 요청이 계약에 맞지 않음 → 400 INVALID_PAYLOAD. 메시지에는 어느 칸이 틀렸는지만 쓴다 (요청 값은 넣지 않음) */
public final class InvalidPayloadException extends RuntimeException {

    public InvalidPayloadException(String message) {
        super(message);
    }
}
