package com.finesse.chess.api;

/** 에러 몸통 {error_code, message} — Python 칩과 같은 코드라 화면 문구를 그대로 쓴다 */
public record ApiError(String errorCode, String message) {
}
