package com.finesse.chess.api;

/** 칩이 직접 만드는 에러 (유저명 형식, 대국 기록 없음 등) */
public class ChessApiException extends RuntimeException {

    private final int status;
    private final String code;

    public ChessApiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
