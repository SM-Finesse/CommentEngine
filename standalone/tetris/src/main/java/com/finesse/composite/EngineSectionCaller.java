package com.finesse.composite;

import com.commentengine.api.Item;
import com.commentengine.api.SectionRequest;
import com.commentengine.api.SectionResponse;
import com.commentengine.api.SectionStatus;
import com.commentengine.util.ErrorCode;
import com.finesse.composite.heavy.FootnoteTidy;
import com.finesse.composite.heavy.SectionCaller;
import com.finesse.composite.heavy.SectionOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link SectionCaller}의 진짜 구현 — {@link EngineClient#section}을 감싸 예외 없이 챕터 결과로 바꾼다 (조각 9 지침 3장 2번).
 * <pre>
 * status: ok                       → ok(text, attempts)     (문장이 비었으면 failed, 이름 뒤 쌍점은 조사로)
 * status: failed                   → failed(attempts)
 * LLM_TIMEOUT · 읽기 시간 초과       → timeout
 * 그 밖 에러 · 닿지 않음 · 회로 열림  → failed
 * </pre>
 * 엔진이 생성 서버 장애로 503·504를 주면 그 챕터는 failed·timeout이 되고, 스트림은 끊기지 않고 done까지 간다.
 */
@Component
public class EngineSectionCaller implements SectionCaller {

    private static final Logger log = LoggerFactory.getLogger(EngineSectionCaller.class);

    private final EngineClient engine;

    public EngineSectionCaller(EngineClient engine) {
        this.engine = engine;
    }

    @Override
    public SectionOutcome call(SectionRequest request) {
        String key = request.section().key();
        try {
            SectionResponse r = engine.section(request);
            log.info("heavy 엔진 응답 {}: status {}, attempts {}, checks {}, versions {}",
                    key, r.status(), r.attempts(), r.checks(), r.versions());
            if (r.status() == SectionStatus.OK && r.text() != null && !r.text().isBlank()) {
                // 이름 뒤 쌍점("Opener 성향: …")만 조사로 다듬음 — 내용은 그대로 (FootnoteTidy)
                String text = FootnoteTidy.apply(r.text(), request.items().stream().map(Item::label).toList());
                return SectionOutcome.ok(text, r.attempts());
            }
            return SectionOutcome.failed(r.attempts());
        } catch (EngineCallException e) {
            log.warn("heavy 챕터 {} 엔진 에러 {}: {}", key, e.code(), e.getMessage());
            return e.code() == ErrorCode.LLM_TIMEOUT ? SectionOutcome.timeout() : SectionOutcome.failed(0);
        } catch (RuntimeException e) {
            log.warn("heavy 챕터 {} 호출 실패: {}", key, e.toString());
            return SectionOutcome.failed(0);
        }
    }
}
