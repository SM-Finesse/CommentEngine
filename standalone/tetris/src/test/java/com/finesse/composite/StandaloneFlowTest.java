package com.finesse.composite;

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
 * 독립 앱 전체 — 가짜 analytics(HTTP 그대로) · 가짜 생성 서버. 엔진은 앱 안의 복사본이 그대로 돈다.
 * 생성 서버를 끄는 시험은 맨 마지막 — 엔진이 닿지 않은 서버를 30초 빼 두므로 뒤 시험에 번진다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "resilience4j.retry.instances.analytics.wait-duration=100ms")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StandaloneFlowTest {

    static final HttpServer ANALYTICS = FakeServers.analytics();
    static final FakeGen GEN = new FakeGen();

    static {
        GEN.start();
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("analytics.base-url", () -> "http://127.0.0.1:" + ANALYTICS.getAddress().getPort());
        r.add("engine.servers", GEN::url);
    }

    @AfterAll
    static void stop() {
        ANALYTICS.stop(0);
        GEN.stop();
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    LightCommentService light;

    final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        GEN.reset();
        light.clearCache();
    }

    HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @Test
    void light는_엔진_복사본이_생성_서버를_부르고_검사에_떨어지면_칩_대체_문장() throws Exception {
        HttpResponse<String> r = get("/api/v1/comment/secretuser?scope=light");
        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode b = FakeServers.JSON.readTree(r.body());
        assertThat(b.path("highlights")).hasSize(3);
        assertThat(b.path("highlights").get(0).path("sentence").asString()).isNotBlank();
        assertThat(GEN.calls.get()).isGreaterThan(0);
        // 생성 서버에 가는 프롬프트에 유저명이 없다
        assertThat(String.join("\n", GEN.bodies)).doesNotContain("secretuser");
    }

    @Test
    void heavy는_엔진_복사본으로_스트림이_done까지_간다() throws Exception {
        HttpResponse<String> r = get("/api/v1/comment/fulluser?scope=heavy");
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/event-stream"));
        assertThat(r.body()).contains("event:start").contains("event:chapter").contains("event:done");
        assertThat(GEN.calls.get()).isGreaterThan(0);
    }

    @Test
    void 생성_서버가_503이면_칩과_같은_503_LLM_UNAVAILABLE() throws Exception {
        GEN.status.set(503);
        HttpResponse<String> r = get("/api/v1/comment/busyuser?scope=light");
        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(r.headers().firstValue("Retry-After")).isPresent();
        assertThat(FakeServers.JSON.readTree(r.body()).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
    }

    @Test
    void 통계_경로와_콜드스타트는_칩과_같다() throws Exception {
        assertThat(get("/api/v1/stats/nosuch").statusCode()).isEqualTo(404);
        assertThat(get("/api/v1/comment/cold?scope=light").statusCode()).isEqualTo(200);
        assertThat(GEN.calls.get()).isZero();
    }

    @Test
    @Order(Integer.MAX_VALUE)
    void 생성_서버에_닿지_않으면_503() throws Exception {
        GEN.stop();
        try {
            HttpResponse<String> r = get("/api/v1/comment/downuser?scope=light");
            assertThat(r.statusCode()).isEqualTo(503);
            assertThat(FakeServers.JSON.readTree(r.body()).path("error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
        } finally {
            GEN.start();
        }
    }
}
