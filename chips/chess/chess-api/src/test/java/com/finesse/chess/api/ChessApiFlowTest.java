package com.finesse.chess.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.commentengine.api.LightRequest;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/** 화면 경로 전체 — 가짜 Lichess · 가짜 엔진. 다시 시도 간격은 시험이 빨리 끝나게 0.1초 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "resilience4j.retry.instances.engine.wait-duration=100ms",
        "lichess.backoff=10ms"})
class ChessApiFlowTest {

    static final HttpServer LICHESS = Fakes.lichess();
    static final int ENGINE_PORT = Fakes.closedPort();
    static HttpServer engine = Fakes.engine(ENGINE_PORT);

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("lichess.base-url", () -> "http://127.0.0.1:" + LICHESS.getAddress().getPort());
        r.add("engine.base-url", () -> "http://127.0.0.1:" + ENGINE_PORT);
    }

    @AfterAll
    static void stopAll() {
        LICHESS.stop(0);
        engine.stop(0);
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    CommentService comments;

    @Autowired
    StatsService stats;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

    final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        Fakes.resetEngine();
        comments.clearCache();
        stats.clear();
        circuitBreakers.circuitBreaker(EngineHttp.NAME).reset();
        Fakes.userCalls.set(0);
        Fakes.gamesCalls.set(0);
    }

    HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    static JsonNode json(HttpResponse<String> r) {
        return Fakes.JSON.readTree(r.body());
    }

    @Test
    void 코멘트는_하이라이트_3개와_엔진_문장을_화면_모양으로_준다() throws Exception {
        HttpResponse<String> r = get("/chess/api/comment/player_a");
        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode b = json(r);
        assertThat(b.path("summary").asString()).isEqualTo("엔진 요약.");
        assertThat(b.path("speed").asString()).isEqualTo("blitz");
        assertThat(b.path("source").asString()).isEqualTo("Lichess");
        assertThat(b.path("attempt_count").asInt()).isEqualTo(2);
        JsonNode h = b.path("highlights");
        assertThat(h).hasSize(3);
        assertThat(h.get(0).path("key").asString()).isEqualTo("color_split");
        assertThat(h.get(0).path("label").asString()).isEqualTo("백과 흑의 점수율 차이");
        assertThat(h.get(0).path("value_text").asString()).isEqualTo("+100.0%p");
        assertThat(h.get(0).path("sentence").asString()).isEqualTo("엔진 문장 color_split.");
        assertThat(Fakes.engineCalls.get()).isEqualTo(1);

        // 엔진 요청: 마감 30초 이하, 식별자 없음, 계약 검사 통과
        JsonNode sent = Fakes.engineBodies.getFirst();
        assertThat(sent.path("deadline_ms").asInt()).isBetween(25_000, 30_000);
        assertThat(sent.toString()).doesNotContain("player_a").doesNotContain("opp1").doesNotContain("Player_");
        assertThat(sent.path("items").get(0).path("degree").asString()).isEqualTo("strong");
        assertThat(sent.path("items").get(0).path("reliability").asString()).isEqualTo("sufficient");

        // 두 번째는 코멘트 캐시 — Lichess도 엔진도 다시 부르지 않는다
        assertThat(get("/chess/api/comment/PLAYER_A").statusCode()).isEqualTo(200);
        assertThat(Fakes.engineCalls.get()).isEqualTo(1);
        assertThat(Fakes.gamesCalls.get()).isEqualTo(1);
    }

    @Test
    void 엔진이_못_쓴_항목과_요약은_칩_대체_문장이고_캐시하지_않는다() throws Exception {
        Fakes.engineMode.set("failed");
        JsonNode b = json(get("/chess/api/comment/player_b"));
        assertThat(b.path("summary").asString()).isEqualTo(CommentService.FALLBACK_SUMMARY);
        assertThat(b.path("highlights").get(0).path("sentence").asString())
                .isEqualTo("백으로 둘 때 점수율이 흑으로 둘 때보다 뚜렷하게 높습니다 (+100.0%p).");
        get("/chess/api/comment/player_b");
        assertThat(Fakes.engineCalls.get()).isEqualTo(2);
        assertThat(Fakes.gamesCalls.get()).isEqualTo(1); // 통계는 캐시
    }

    @Test
    void 엔진_에러는_테트리스_칩과_같은_규칙으로_바꾼다() throws Exception {
        Fakes.engineMode.set("503");
        HttpResponse<String> r = get("/chess/api/comment/player_c");
        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(r.headers().firstValue("Retry-After")).contains("7");
        assertThat(json(r).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
        assertThat(Fakes.engineCalls.get()).isEqualTo(1); // 엔진이 답한 에러는 다시 부르지 않는다

        Fakes.engineMode.set("504");
        assertThat(get("/chess/api/comment/player_c").statusCode()).isEqualTo(504);
        Fakes.engineMode.set("400");
        HttpResponse<String> bad = get("/chess/api/comment/player_c");
        assertThat(bad.statusCode()).isEqualTo(500);
        assertThat(json(bad).path("error_code").asString()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void 엔진에_닿지_않으면_두_번_시도하고_503_Retry_After_5() throws Exception {
        engine.stop(0);
        try {
            HttpResponse<String> r = get("/chess/api/comment/player_d");
            assertThat(r.statusCode()).isEqualTo(503);
            assertThat(r.headers().firstValue("Retry-After")).contains("5");
            assertThat(json(r).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
        } finally {
            engine = Fakes.engine(ENGINE_PORT);
        }
    }

    @Test
    void Lichess_에러와_유저명_형식() throws Exception {
        assertThat(get("/chess/api/comment/a").statusCode()).isEqualTo(400);
        assertThat(json(get("/chess/api/comment/a")).path("error_code").asString()).isEqualTo("INVALID_USERNAME");
        assertThat(json(get("/chess/api/comment/nosuch")).path("error_code").asString()).isEqualTo("USER_NOT_FOUND");
        HttpResponse<String> limited = get("/chess/api/comment/limited");
        assertThat(limited.statusCode()).isEqualTo(503);
        assertThat(limited.headers().firstValue("Retry-After")).contains("60");
        assertThat(json(limited).path("error_code").asString()).isEqualTo("SOURCE_RATE_LIMITED");
        assertThat(get("/chess/api/comment/player_e?perf=atomic").statusCode()).isEqualTo(400);
        assertThat(Fakes.engineCalls.get()).isZero();
    }

    @Test
    void 콜드스타트는_엔진을_부르지_않고_판수가_없으면_422() throws Exception {
        HttpResponse<String> cold = get("/chess/api/comment/cold");
        assertThat(cold.statusCode()).isEqualTo(200);
        assertThat(json(cold).path("summary").asString()).isEqualTo(CommentService.COLD_START_SUMMARY);
        assertThat(json(cold).path("highlights")).isEmpty();
        assertThat(Fakes.gamesCalls.get()).isZero(); // 누적 판수가 모자라 게임은 받지 않는다

        HttpResponse<String> none = get("/chess/api/comment/nogames");
        assertThat(none.statusCode()).isEqualTo(422);
        assertThat(json(none).path("error_code").asString()).isEqualTo("NO_METRICS");
        assertThat(Fakes.engineCalls.get()).isZero();
    }

    @Test
    void 엔진_요청_경로는_엔진을_부르지_않고_계약을_지킨다() throws Exception {
        HttpResponse<String> r = get("/chess/api/engine-request/player_f");
        assertThat(r.statusCode()).isEqualTo(200);
        LightRequest req = Fakes.JSON.readValue(r.body(), LightRequest.class);
        Validator v = Validation.buildDefaultValidatorFactory().getValidator();
        assertThat(v.validate(req)).isEmpty();
        assertThat(req.items()).hasSize(3);
        assertThat(Fakes.engineCalls.get()).isZero();
    }

    @Test
    void 통계_경로는_판정_11개와_메타를_준다() throws Exception {
        JsonNode b = json(get("/chess/api/stats/player_g"));
        assertThat(b.path("meta").path("usable_games").asInt()).isEqualTo(40);
        assertThat(b.path("meta").path("ranges_version").asString()).startsWith("provisional-");
        assertThat(b.path("result").path("highlight_judgement").path("metrics")).hasSize(11);
        assertThat(b.toString()).doesNotContain("opp1");
    }

    @Test
    void 헬스() throws Exception {
        assertThat(get("/chess/api/health").body()).contains("UP");
    }
}
