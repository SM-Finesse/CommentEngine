package com.finesse.chess.calc.collector;

/** Lichess에서 데이터를 받지 못함. 아래 세 가지로만 나간다 */
public abstract sealed class LichessException extends RuntimeException
        permits LichessException.NotFound, LichessException.RateLimited, LichessException.Unavailable {

    LichessException(String message, Throwable cause) {
        super(message, cause);
    }

    /** 404, 닫힌 계정(disabled), 이용 약관 위반 계정(tosViolation) */
    public static final class NotFound extends LichessException {
        public NotFound(String message) {
            super(message, null);
        }
    }

    /**
     * 429(lichess 권고: 1분 기다림), 또는 우리 쪽 줄(동시 스트림 1개)이 너무 길 때.
     *
     * @see #retryAfterSeconds()
     */
    public static final class RateLimited extends LichessException {
        private final int retryAfterSeconds;

        public RateLimited(String message, int retryAfterSeconds) {
            super(message, null);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public int retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    /** 시간 초과·연결 실패·5xx·형식이 다른 응답 (다시 시도한 뒤에도) */
    public static final class Unavailable extends LichessException {
        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
