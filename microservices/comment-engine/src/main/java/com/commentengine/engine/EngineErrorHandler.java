package com.commentengine.engine;

import com.commentengine.util.ErrorCode;
import com.commentengine.util.ErrorResponse;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * 에러 몸통은 util {@link ErrorResponse} {error_code, message}.
 * <ul>
 *   <li>요청이 틀림 (검증 실패 · 깨진 JSON · 칸 타입 · key 중복) → 400 INVALID_PAYLOAD. 메시지에는 어느 칸인지만</li>
 *   <li>생성 장애 → 502 · 503 · 504, 503이면 Retry-After 헤더</li>
 *   <li>그 밖 (틀 조립 실패 등) → 500 LLM_FORMAT (util 에러 코드에 500용이 없음)</li>
 * </ul>
 */
@RestControllerAdvice
public class EngineErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(EngineErrorHandler.class);
    private static final Pattern CAMEL = Pattern.compile("([a-z0-9])([A-Z])");

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalid(MethodArgumentNotValidException e) {
        String fields = e.getBindingResult().getFieldErrors().stream()
                .map(f -> snake(f.getField()))
                .distinct()
                .sorted()
                .collect(Collectors.joining(", "));
        return badRequest("잘못된 칸: " + (fields.isEmpty() ? "요청 몸통" : fields));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> invalid(HandlerMethodValidationException e) {
        return badRequest("요청 검증 실패");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        return badRequest("요청 몸통을 읽을 수 없음 (JSON 형식이나 칸 타입이 틀림)");
    }

    @ExceptionHandler(InvalidPayloadException.class)
    ResponseEntity<ErrorResponse> invalid(InvalidPayloadException e) {
        return badRequest(e.getMessage());
    }

    @ExceptionHandler(EngineFailure.class)
    ResponseEntity<ErrorResponse> failure(EngineFailure e) {
        log.warn("생성 장애 {}: {}", e.code(), e.getMessage());
        ResponseEntity.BodyBuilder res = ResponseEntity.status(e.code().status());
        if (e.retryAfterSeconds() != null) {
            res.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()));
        }
        return res.body(ErrorResponse.of(e.code(), e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        // 스프링이 정한 상태가 있는 예외(없는 경로 404, 메서드 405, 형식 415 등)는 그 상태 그대로
        if (e instanceof org.springframework.web.ErrorResponse spring) {
            HttpStatusCode status = spring.getStatusCode();
            ErrorCode code = status.is4xxClientError() ? ErrorCode.INVALID_PAYLOAD : ErrorCode.LLM_FORMAT;
            return ResponseEntity.status(status)
                    .body(ErrorResponse.of(code, "요청을 처리할 수 없음 (HTTP " + status.value() + ")"));
        }
        log.error("엔진 내부 오류", e);
        return ResponseEntity.internalServerError()
                .body(ErrorResponse.of(ErrorCode.LLM_FORMAT, "엔진 내부 오류로 코멘트를 만들지 못함"));
    }

    private static ResponseEntity<ErrorResponse> badRequest(String message) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(ErrorCode.INVALID_PAYLOAD, message));
    }

    /** 자바 칸 이름 → 계약 칸 이름 (deadlineMs → deadline_ms, items[0].valueText → items[0].value_text) */
    static String snake(String field) {
        Matcher m = CAMEL.matcher(field);
        return m.replaceAll(r -> r.group(1) + "_" + r.group(2).toLowerCase(Locale.ROOT));
    }
}
