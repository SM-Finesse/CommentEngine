package com.finesse.chess.api;

import com.commentengine.util.ErrorCode;

/**
 * 엔진 쪽 에러를 화면 에러로 바꾸기 위한 예외 (테트리스 칩과 같음). 엔진이 <b>답한</b> 에러는 다시 부르지 않고 회로에도 세지 않는다.
 */
public class EngineCallException extends RuntimeException {

    private final ErrorCode code;
    private final Integer retryAfterSeconds;

    public EngineCallException(ErrorCode code, String message, Integer retryAfterSeconds) {
        super(message);
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ErrorCode code() {
        return code;
    }

    /** 화면에 넘길 Retry-After(초). 없으면 null */
    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
