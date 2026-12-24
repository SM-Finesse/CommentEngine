package com.finesse.chess.api;

import com.commentengine.api.LightRequest;
import com.finesse.chess.calc.ChessAnalysisOutcome;
import com.finesse.chess.calc.ChessCalculatorFacade;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 경로는 Python 칩과 같다 (화면을 그대로 쓴다). 테트리스 칩(/api/**)과 겹치지 않게 /chess/api로 시작한다.
 * <pre>
 * GET /chess/api/health
 * GET /chess/api/comment/{username}          Lichess → 지표 → 엔진 → 화면 응답
 * GET /chess/api/engine-request/{username}   엔진에 보낼 요청 JSON (엔진은 부르지 않음, QA용)
 * GET /chess/api/stats/{username}            지표 계산 결과 (Java 칩에서 추가 — 지표 확인용)
 * </pre>
 * 모두 {@code ?perf=bullet|blitz|rapid|classical}을 받는다. 없으면 누적 판수가 가장 많은 시간 규칙.
 */
@RestController
public class ChessController {

    /** Lichess 유저명 규칙 */
    static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_-]{2,30}$");

    private final CommentService comments;
    private final StatsService stats;

    public ChessController(CommentService comments, StatsService stats) {
        this.comments = comments;
        this.stats = stats;
    }

    @GetMapping("/chess/api/health")
    Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @GetMapping("/chess/api/comment/{username}")
    ChessCommentResponse comment(@PathVariable String username, @RequestParam(required = false) String perf) {
        return comments.light(checkUsername(username), checkPerf(perf));
    }

    @GetMapping("/chess/api/engine-request/{username}")
    ResponseEntity<LightRequest> engineRequest(@PathVariable String username,
                                               @RequestParam(required = false) String perf) {
        LightRequest r = comments.engineRequest(checkUsername(username), checkPerf(perf));
        return r == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(r);
    }

    @GetMapping("/chess/api/stats/{username}")
    ChessAnalysisOutcome stats(@PathVariable String username, @RequestParam(required = false) String perf) {
        return stats.analyze(checkUsername(username), checkPerf(perf));
    }

    static String checkUsername(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw new ChessApiException(400, "INVALID_USERNAME", "유저명 형식이 아닙니다");
        }
        return username;
    }

    static String checkPerf(String perf) {
        if (perf == null || perf.isBlank()) {
            return null;
        }
        if (!ChessCalculatorFacade.SPEEDS.contains(perf)) {
            throw new ChessApiException(400, "BAD_REQUEST", "perf는 bullet · blitz · rapid · classical 중 하나입니다");
        }
        return perf;
    }
}
