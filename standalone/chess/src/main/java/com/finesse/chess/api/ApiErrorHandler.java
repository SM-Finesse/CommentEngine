package com.finesse.chess.api;

import com.finesse.chess.calc.collector.LichessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 에러 응답 {error_code, message} — Python 칩과 같은 코드 (화면 app.js의 문구를 그대로 쓴다).
 * <pre>
 * 400 INVALID_USERNAME · 404 USER_NOT_FOUND · 422 NO_METRICS
 * 502 SOURCE_UNAVAILABLE · 503 SOURCE_RATE_LIMITED (+Retry-After)
 * 엔진 (테트리스 칩과 같은 규칙):
 * 503 LLM_UNAVAILABLE (+Retry-After, 엔진 값이 없으면 5) · 504 LLM_TIMEOUT · 502 LLM_FORMAT
 * 500 INTERNAL_ERROR (엔진 400 — 칩이 계약을 어김, log.error)
 * </pre>
 */
@RestControllerAdvice
public class ApiErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

    static final int DEFAULT_ENGINE_RETRY_AFTER_SECONDS = 5;

    @ExceptionHandler(ChessApiException.class)
    ResponseEntity<ApiError> chess(ChessApiException e) {
        return ResponseEntity.status(e.status()).body(new ApiError(e.code(), e.getMessage()));
    }

    @ExceptionHandler(LichessException.class)
    ResponseEntity<ApiError> lichess(LichessException e) {
        return switch (e) {
            case LichessException.NotFound nf -> ResponseEntity.status(404)
                    .body(new ApiError("USER_NOT_FOUND", nf.getMessage()));
            case LichessException.RateLimited rl -> ResponseEntity.status(503)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(rl.retryAfterSeconds()))
                    .body(new ApiError("SOURCE_RATE_LIMITED", rl.getMessage()));
            case LichessException.Unavailable un -> {
                log.warn("Lichess를 쓸 수 없음: {}", un.getMessage());
                yield ResponseEntity.status(502).body(new ApiError("SOURCE_UNAVAILABLE", un.getMessage()));
            }
        };
    }

    @ExceptionHandler(EngineCallException.class)
    ResponseEntity<ApiError> engine(EngineCallException e) {
        return switch (e.code()) {
            case LLM_UNAVAILABLE -> ResponseEntity.status(503)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(
                            e.retryAfterSeconds() == null ? DEFAULT_ENGINE_RETRY_AFTER_SECONDS : e.retryAfterSeconds()))
                    .body(new ApiError("LLM_UNAVAILABLE", "코멘트 엔진을 지금 쓸 수 없습니다"));
            case LLM_TIMEOUT -> ResponseEntity.status(504).body(new ApiError("LLM_TIMEOUT", "코멘트 엔진 응답 시간 초과"));
            case LLM_FORMAT -> ResponseEntity.status(502)
                    .body(new ApiError("LLM_FORMAT", "코멘트 엔진이 코멘트를 만들지 못했습니다"));
            case INVALID_PAYLOAD -> {
                log.error("엔진이 요청을 거절함 (칩 계약 위반): {}", e.getMessage());
                yield ResponseEntity.status(500)
                        .body(new ApiError("INTERNAL_ERROR", "코멘트 요청을 만드는 중 문제가 생겼습니다"));
            }
        };
    }
}
