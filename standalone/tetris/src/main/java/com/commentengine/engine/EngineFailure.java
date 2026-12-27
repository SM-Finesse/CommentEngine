package com.commentengine.engine;

import com.commentengine.util.ErrorCode;

/**
 * 생성 장애. 요청 전체를 이 에러 코드로 끝낸다.
 *
 * <p>검사 실패는 장애가 아니라 다시 만들기로 처리하므로 이 예외를 쓰지 않는다.
 */
public final class EngineFailure extends RuntimeException {

    private final ErrorCode code;
    private final Integer retryAfterSeconds;

    public EngineFailure(ErrorCode code, Integer retryAfterSeconds, String message) {
        super(message);
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    static EngineFailure timeout(String message) {
        return new EngineFailure(ErrorCode.LLM_TIMEOUT, null, message);
    }

    static EngineFailure unavailable(int retryAfterSeconds, String message) {
        return new EngineFailure(ErrorCode.LLM_UNAVAILABLE, retryAfterSeconds, message);
    }

    static EngineFailure format(String message) {
        return new EngineFailure(ErrorCode.LLM_FORMAT, null, message);
    }

    public ErrorCode code() {
        return code;
    }

    /** 503일 때 Retry-After 헤더에 넣을 초. 나머지는 null */
    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
