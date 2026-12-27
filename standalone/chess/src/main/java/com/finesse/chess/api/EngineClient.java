package com.finesse.chess.api;

import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.commentengine.engine.EngineFailure;
import com.commentengine.engine.InvalidPayloadException;
import com.commentengine.util.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 엔진 호출 — 독립 앱에서는 HTTP가 아니라 엔진 복사본의 {@code CommentService.light}를 메서드로 부른다.
 * 칩의 EngineClient · EngineHttp 자리이고, 호출하는 쪽({@link CommentService})이 보는 모양은 같다:
 * 성공이면 {@link LightResponse}, 실패면 {@link EngineCallException}(같은 에러 코드).
 * <ul>
 *   <li>엔진 HTTP 입구가 하던 계약 검사(@Valid)를 여기서 Validator로 한다 → 틀리면 INVALID_PAYLOAD</li>
 *   <li>엔진의 생성 장애 {@link EngineFailure} → 같은 코드 · 같은 Retry-After</li>
 *   <li>엔진 안의 그 밖 예외 → LLM_FORMAT (엔진 HTTP 입구의 500 LLM_FORMAT과 같음)</li>
 * </ul>
 * 네트워크 구간이 없으므로 다시 시도 · 회로 차단기(Resilience4j)는 없다. 엔진 → 생성 서버 구간은 엔진이 그대로 처리한다.
 */
@Component
public class EngineClient {

    private final com.commentengine.engine.CommentService engine;
    private final Validator validator;

    public EngineClient(com.commentengine.engine.CommentService engine, Validator validator) {
        this.engine = engine;
        this.validator = validator;
    }

    /** 엔진 light. 마감은 지금 + request.deadlineMs (엔진이 받은 시각 기준으로 지키는 것과 같음) */
    public LightResponse light(LightRequest request) {
        Set<ConstraintViolation<LightRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String fields = violations.stream().map(v -> v.getPropertyPath().toString()).distinct().sorted()
                    .collect(Collectors.joining(", "));
            throw new EngineCallException(ErrorCode.INVALID_PAYLOAD, "잘못된 칸: " + fields, null);
        }
        try {
            return engine.light(request, Instant.now());
        } catch (EngineFailure e) {
            throw new EngineCallException(e.code(), e.getMessage(), e.retryAfterSeconds());
        } catch (InvalidPayloadException e) {
            throw new EngineCallException(ErrorCode.INVALID_PAYLOAD, e.getMessage(), null);
        } catch (RuntimeException e) {
            throw new EngineCallException(ErrorCode.LLM_FORMAT, "엔진 내부 오류로 코멘트를 만들지 못함: " + e.getMessage(), null);
        }
    }
}
