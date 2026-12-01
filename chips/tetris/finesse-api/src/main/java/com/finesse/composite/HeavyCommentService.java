package com.finesse.composite;

import com.finesse.composite.heavy.HeavyEvents;
import com.finesse.composite.heavy.HeavyEvents.StreamError;
import com.finesse.composite.heavy.HeavyStream;
import com.finesse.composite.heavy.SectionCaller;
import com.finesse.composite.heavy.SseHeavyEvents;
import com.finesse.tetris.api.StatsResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * heavy 코멘트 스트림 (설계서 7장 heavy, 조각 9 지침 3장 3·4번) — 모놀리식 {@code CommentService.getHeavyStream}·{@code streamHeavy}.
 * <ol>
 *   <li>{@code SseEmitter(150초)}를 만들고 바로 {@code start}</li>
 *   <li>다른 스레드에서 통계를 받는다. 200이 아니면 analytics가 준 {error_code, message}·Retry-After로 {@code error} 하나 보내고 닫는다</li>
 *   <li>통계가 오면 {@link HeavyStream}</li>
 * </ol>
 */
@Service
public class HeavyCommentService {

    private static final Logger log = LoggerFactory.getLogger(HeavyCommentService.class);

    /** emitter 자체 시간 제한 — 실제 마감(heavy.deadline-seconds, 통계 뒤 60초)보다 넉넉히. 연결이 일찍 끊기지만 않으면 된다 */
    static final long EMITTER_TIMEOUT_MS = 150_000;

    static final String UNAVAILABLE_CODE = "TETRIO_API_UNAVAILABLE";
    static final String UNAVAILABLE_MESSAGE = "일시적으로 조회할 수 없습니다, 잠시 후 다시 시도";

    private final AnalyticsHttp analytics;
    private final HeavyStream stream;
    private final SectionCaller caller;
    private final ExecutorService executor;
    private final int analyticsCircuitOpenSeconds;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public HeavyCommentService(AnalyticsHttp analytics, HeavyStream stream, SectionCaller caller,
                               @Qualifier("heavyCallers") ExecutorService executor,
                               @Value("${resilience4j.circuitbreaker.instances.analytics.wait-duration-in-open-state}")
                               Duration analyticsCircuitOpen) {
        this.analytics = analytics;
        this.stream = stream;
        this.caller = caller;
        this.executor = executor;
        this.analyticsCircuitOpenSeconds = (int) Math.max(1, analyticsCircuitOpen.toSeconds());
    }

    /** @param rawUsername 화면이 보낸 그대로(인코딩된) 유저명 */
    public SseEmitter stream(String rawUsername) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        HeavyEvents events = new SseHeavyEvents(emitter);
        // 통계(최대 20초)를 기다리는 동안 화면이 "첫 이벤트 없음"으로 끊지 않게 바로 start (모놀리식 sendStart)
        HeavyStream.start(events);
        executor.execute(() -> streamAfterStats(rawUsername, events));
        return emitter;
    }

    private void streamAfterStats(String rawUsername, HeavyEvents events) {
        AnalyticsHttp.Relayed relayed;
        try {
            relayed = analytics.get("/api/v1/stats/" + rawUsername);
        } catch (AnalyticsUnreachableException | AnalyticsTimeoutException e) {
            failStats(events, new StreamError(UNAVAILABLE_CODE, UNAVAILABLE_MESSAGE,
                    StatsRelayController.UNREACHABLE_RETRY_AFTER_SECONDS), e.getMessage());
            return;
        } catch (CallNotPermittedException e) {
            failStats(events, new StreamError(UNAVAILABLE_CODE, UNAVAILABLE_MESSAGE, analyticsCircuitOpenSeconds),
                    "tetris-analytics 회로 열림");
            return;
        } catch (RuntimeException e) {
            failStats(events, new StreamError(UNAVAILABLE_CODE, UNAVAILABLE_MESSAGE, null), e.toString());
            return;
        }
        if (relayed.status() != 200) {
            failStats(events, statsError(relayed), "analytics HTTP " + relayed.status());
            return;
        }
        long statsDone = System.nanoTime();
        StatsResponse stats;
        try {
            stats = mapper.readValue(relayed.body(), StatsResponse.class);
        } catch (RuntimeException e) {
            failStats(events, new StreamError(UNAVAILABLE_CODE, UNAVAILABLE_MESSAGE, null), "통계 본문을 읽지 못함: " + e);
            return;
        }
        stream.run(stats, statsDone, events, caller);
    }

    /**
     * analytics가 에러로 답한 통계 — 그 응답의 {error_code, message}와 Retry-After(없으면 본문 retry_after_seconds)를 그대로.
     * SSE에는 헤더를 실을 수 없어 retry_after_seconds로 보낸다 (모놀리식 sendStatsFailure).
     */
    StreamError statsError(AnalyticsHttp.Relayed r) {
        String code = UNAVAILABLE_CODE;
        String message = UNAVAILABLE_MESSAGE;
        Integer retryAfter = parseSeconds(r.retryAfter());
        try {
            JsonNode body = mapper.readTree(new String(r.body(), StandardCharsets.UTF_8));
            code = body.path("error_code").asString(code);
            message = body.path("message").asString(message);
            if (retryAfter == null && body.path("retry_after_seconds").isNumber()) {
                retryAfter = body.path("retry_after_seconds").asInt();
            }
        } catch (RuntimeException ignored) {
            // 본문이 JSON이 아님 — 통계를 못 받은 것으로
        }
        return new StreamError(code, message, retryAfter);
    }

    private static Integer parseSeconds(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void failStats(HeavyEvents events, StreamError error, String why) {
        log.warn("heavy 스트림 시작 전 통계 실패({}): {}", error.errorCode(), why);
        events.error(error);
        events.complete();
    }
}
