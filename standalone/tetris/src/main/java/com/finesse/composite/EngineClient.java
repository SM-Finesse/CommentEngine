package com.finesse.composite;

import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.commentengine.api.SectionRequest;
import com.commentengine.api.SectionResponse;
import com.commentengine.engine.CommentService;
import com.commentengine.engine.EngineFailure;
import com.commentengine.engine.InvalidPayloadException;
import com.commentengine.util.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 엔진 호출 — 독립 앱에서는 HTTP가 아니라 엔진 복사본의 {@link CommentService}를 메서드로 부른다 (light · section).
 * finesse-api의 EngineClient · EngineHttp 자리이고, 부르는 쪽(LightCommentService · EngineSectionCaller)이 보는 모양은 같다:
 * 성공이면 엔진 응답, 실패면 {@link EngineCallException}(같은 에러 코드).
 * <ul>
 *   <li>엔진 HTTP 입구가 하던 계약 검사(@Valid)를 여기서 Validator로 한다 → 틀리면 INVALID_PAYLOAD</li>
 *   <li>엔진의 생성 장애 {@link EngineFailure} → 같은 코드 · 같은 Retry-After</li>
 *   <li>엔진 안의 그 밖 예외 → LLM_FORMAT (엔진 HTTP 입구의 500 LLM_FORMAT과 같음)</li>
 * </ul>
 * 칩 → 엔진 네트워크 구간이 없으므로 그 구간의 다시 시도 · 회로 차단기(Resilience4j engine)는 없다.
 * tetris-analytics 구간(AnalyticsHttp)의 Resilience4j는 그대로다.
 */
@Component
public class EngineClient {

    private final CommentService engine;
    private final Validator validator;

    public EngineClient(CommentService engine, Validator validator) {
        this.engine = engine;
        this.validator = validator;
    }

    /** 엔진 light. 마감은 엔진이 받은 시각 + request.deadlineMs (엔진 HTTP 입구와 같음) */
    public LightResponse light(LightRequest request) {
        return guard(request, () -> engine.light(request, Instant.now()));
    }

    /** 엔진 section (heavy 챕터 하나) */
    public SectionResponse section(SectionRequest request) {
        return guard(request, () -> engine.section(request, Instant.now()));
    }

    private <T> T guard(Object request, Supplier<T> call) {
        Set<ConstraintViolation<Object>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String fields = violations.stream().map(v -> v.getPropertyPath().toString()).distinct().sorted()
                    .collect(Collectors.joining(", "));
            throw new EngineCallException(ErrorCode.INVALID_PAYLOAD, "잘못된 칸: " + fields, null);
        }
        try {
            return call.get();
        } catch (EngineFailure e) {
            throw new EngineCallException(e.code(), e.getMessage(), e.retryAfterSeconds());
        } catch (InvalidPayloadException e) {
            throw new EngineCallException(ErrorCode.INVALID_PAYLOAD, e.getMessage(), null);
        } catch (RuntimeException e) {
            throw new EngineCallException(ErrorCode.LLM_FORMAT, "엔진 내부 오류로 코멘트를 만들지 못함: " + e.getMessage(), null);
        }
    }
}
