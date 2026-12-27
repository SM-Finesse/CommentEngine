package com.finesse.composite.heavy;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * heavy 스트림이 화면에 보내는 이벤트 (조각 9 지침 2.2). 이벤트 이름·data 모양은 모놀리식과 같다:
 * <pre>
 * event: start    data: {"total_chapters":8}
 * event: chapter  id: tr_trend  data: {"chapter_id":"tr_trend","status":"ok","footnote":"…","attempt_count":0}
 * : ping
 * event: done     data: {"completed":7,"failed_chapters":["defense"],"meta":{"elapsed_ms":23110}}
 * event: error    data: {"error_code":"USER_NOT_FOUND","message":"…","retry_after_seconds":5}
 * </pre>
 * 보내다 실패하면(화면이 닫힘) false를 돌려주고, 그 뒤로는 보내지 않는다. 진짜 구현은 {@link SseHeavyEvents},
 * 시험에서는 받은 이벤트를 목록에 쌓는 구현을 쓴다.
 */
public interface HeavyEvents {

    /** @param totalChapters 이번 스트림에서 올 챕터 수 (늘 8) */
    boolean start(int totalChapters);

    boolean chapter(ChapterResult chapter);

    boolean ping();

    boolean done(Done done);

    boolean error(StreamError error);

    /** 스트림을 닫는다 */
    void complete();

    // ---- data (JSON은 설정의 SNAKE_CASE, 빈 칸은 빠짐) ----

    /** start — 이번 스트림에서 올 챕터 수 */
    record Start(int totalChapters) {
    }

    /** 챕터 하나. status는 ok·failed·timeout. footnote·attemptCount는 없으면 칸째 빠짐 (모놀리식 HeavyCommentResponse.ChapterResult) */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ChapterResult(String chapterId, String status, String footnote, Integer attemptCount) {

        public static final String OK = "ok";
        public static final String FAILED = "failed";
        public static final String TIMEOUT = "timeout";

        public boolean ok() {
            return OK.equals(status);
        }
    }

    /** done — 항상 마지막. 몇 개가 끝났고 어느 챕터가 실패했는지 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Done(int completed, List<String> failedChapters, Meta meta) {

        public record Meta(long elapsedMs) {
        }
    }

    /** error — 통계 단계가 실패했을 때 하나만 보내고 닫는다. retryAfterSeconds는 없으면 빠짐 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record StreamError(String errorCode, String message, Integer retryAfterSeconds) {
    }
}
