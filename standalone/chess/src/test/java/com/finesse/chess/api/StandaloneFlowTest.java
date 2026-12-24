package com.finesse.chess.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * 독립 앱 전체 — 가짜 Lichess · 가짜 생성 서버. 엔진은 앱 안의 복사본이 그대로 돈다
 * (프롬프트 틀은 config/prompts, 엔진 설정은 config/comment-engine.yml).
 * 생성 서버를 끄는 시험은 맨 마지막 — 엔진이 닿지 않은 서버를 30초 빼 두므로(engine.exclude-seconds) 뒤 시험에 번진다.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "lichess.backoff=10ms")
class StandaloneFlowTest {

    static final HttpServer LICHESS = Fakes.lichess();
    static final int GEN_PORT = Fakes.closedPort();
    static HttpServer gen = Fakes.gen(GEN_PORT);

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("lichess.base-url", () -> "http://127.0.0.1:" + LICHESS.getAddress().getPort());
        r.add("engine.servers", () -> "http://127.0.0.1:" + GEN_PORT);
    }

    @AfterAll
    static void stopAll() {
        LICHESS.stop(0);
        gen.stop(0);
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    CommentService comments;

    @Autowired
    StatsService stats;

    final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        Fakes.resetGen();
        comments.clearCache();
        stats.clear();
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
    void 엔진_복사본이_생성_서버를_부르고_검사에_떨어진_문장은_칩_대체_문장() throws Exception {
        HttpResponse<String> r = get("/chess/api/comment/player_a");
        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode b = json(r);
        assertThat(b.path("highlights")).hasSize(3);
        assertThat(b.path("highlights").get(0).path("sentence").asString())
                .isEqualTo("백으로 둘 때 점수율이 흑으로 둘 때보다 뚜렷하게 높습니다 (+100.0%p).");
        assertThat(b.path("summary").asString()).isEqualTo(CommentService.FALLBACK_SUMMARY);
        // 엔진이 항목 3개 + 요약을 검사 실패로 다시 만듦 (항목마다 3번)
        assertThat(Fakes.genCalls.get()).isEqualTo(12);
        // 생성 서버에 가는 프롬프트에도 유저명 · 상대가 없다
        assertThat(String.join("\n", Fakes.genBodies)).doesNotContain("player_a").doesNotContain("opp1");

        // 대체 문장이 섞이면 캐시하지 않는다 (통계는 캐시)
        get("/chess/api/comment/player_a");
        assertThat(Fakes.genCalls.get()).isEqualTo(24);
        assertThat(Fakes.gamesCalls.get()).isEqualTo(1);
    }

    @Test
    void 생성_서버가_503이면_칩과_같은_503_LLM_UNAVAILABLE() throws Exception {
        Fakes.genStatus.set(503);
        HttpResponse<String> r = get("/chess/api/comment/player_b");
        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(r.headers().firstValue("Retry-After")).isPresent();
        assertThat(json(r).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
    }

    @Test
    @Order(Integer.MAX_VALUE)
    void 생성_서버에_닿지_않으면_503() throws Exception {
        gen.stop(0);
        try {
            HttpResponse<String> r = get("/chess/api/comment/player_c");
            assertThat(r.statusCode()).isEqualTo(503);
            assertThat(json(r).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
        } finally {
            gen = Fakes.gen(GEN_PORT);
        }
    }

    @Test
    void Lichess_에러와_유저명_형식은_칩과_같다() throws Exception {
        assertThat(json(get("/chess/api/comment/a")).path("error_code").asString()).isEqualTo("INVALID_USERNAME");
        assertThat(json(get("/chess/api/comment/nosuch")).path("error_code").asString()).isEqualTo("USER_NOT_FOUND");
        HttpResponse<String> limited = get("/chess/api/comment/limited");
        assertThat(limited.statusCode()).isEqualTo(503);
        assertThat(limited.headers().firstValue("Retry-After")).contains("60");
        assertThat(json(get("/chess/api/comment/nogames")).path("error_code").asString()).isEqualTo("NO_METRICS");
        assertThat(json(get("/chess/api/comment/cold")).path("summary").asString())
                .isEqualTo(CommentService.COLD_START_SUMMARY);
        assertThat(Fakes.genCalls.get()).isZero();
    }

    @Test
    void 엔진_요청_통계_헬스_경로() throws Exception {
        assertThat(json(get("/chess/api/engine-request/player_d")).path("items")).hasSize(3);
        assertThat(json(get("/chess/api/stats/player_d")).path("result").path("highlight_judgement")
                .path("metrics")).hasSize(11);
        assertThat(get("/chess/api/health").body()).contains("UP");
        assertThat(Fakes.genCalls.get()).isZero();
    }
}
