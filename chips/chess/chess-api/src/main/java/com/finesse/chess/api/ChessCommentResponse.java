package com.finesse.chess.api;

import java.util.List;

/**
 * 화면 응답 (Python 칩과 같은 모양 — 화면 app.js를 그대로 쓴다).
 *
 * @param speed         분석한 시간 규칙 (bullet·blitz·rapid·classical)
 * @param attemptCount  엔진 items[].attempts 중 가장 큰 값 (엔진을 부르지 않았으면 0)
 */
public record ChessCommentResponse(String summary, List<Highlight> highlights, String speed, int attemptCount,
                                   String source) {

    public record Highlight(String key, String label, String valueText, String sentence) {
    }
}
