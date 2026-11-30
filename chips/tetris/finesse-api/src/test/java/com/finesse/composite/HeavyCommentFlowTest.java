package com.finesse.composite;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * heavy 스트림 GET /api/v1/comment/{username}?scope=heavy — 가짜 analytics + 가짜 엔진 (조각 9 지침 3.1의 1~7).
 * 8번(light 그대로)은 같은 회로를 쓰는 {@link LightCommentFlowTest}·{@link EngineResilienceTest}가 그대로 통과하는 것으로 본다.
 * 엔진·analytics를 껐다 켜는 시험이 있어 매번 회로를 처음 상태로 돌린다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "resilience4j.retry.instances.engine.wait-duration=100ms",
        "resilience4j.retry.instances.analytics.wait-duration=100ms"})
class HeavyCommentFlowTest {

    static final int ANALYTICS_PORT = FakeServers.closedPort();
    static HttpServer analytics = FakeServers.analytics(ANALYTICS_PORT);
    static final FakeServers.Engine ENGINE = new FakeServers.Engine();
    static final java.util.concurrent.atomic.AtomicInteger RUN = new java.util.concurrent.atomic.AtomicInteger();
    static final int ENGINE_PORT = FakeServers.closedPort();

    static {
        ENGINE.start(ENGINE_PORT);
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("analytics.base-url", () -> "http://127.0.0.1:" + ANALYTICS_PORT);
        r.add("engine.base-url", () -> "http://127.0.0.1:" + ENGINE_PORT);
    }

    @AfterAll
    static void stop() {
        analytics.stop(0);
        ENGINE.stop();
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @BeforeEach
    void reset() {
        ENGINE.reset();
        // 시험마다 updated_at을 바꿔 캐시 열쇠가 달라지게 — 앞 시험의 ok 챕터가 캐시에서 나오지 않게
        FakeServers.updatedAt = "2026-11-30T09:00:%02dZ".formatted(RUN.incrementAndGet());
        circuitBreakers.circuitBreaker(EngineHttp.NAME).reset();
        circuitBreakers.circuitBreaker(AnalyticsHttp.NAME).reset();
    }

    @Test
    void 정상이면_start_chapter_8개_done_순서이고_data는_snake_case() throws Exception {
        List<Event> ev = events(get("/api/v1/comment/fulluser?scope=heavy").body());

        assertThat(names(ev)).containsExactly("start", "chapter", "chapter", "chapter", "chapter",
                "chapter", "chapter", "chapter", "chapter", "done");
        assertThat(ev.get(0).data.path("total_chapters").asInt()).isEqualTo(8);
        List<String> ids = ev.stream().filter(e -> e.name.equals("chapter")).map(e -> e.data.path("chapter_id").asString()).toList();
        assertThat(ids).containsExactlyInAnyOrder("tr_trend", "playstyle", "attack", "defense", "strength_split",
                "comeback_rate", "session_vs_slope", "rivals");
        JsonNode attack = chapter(ev, "attack");
        assertThat(attack.path("status").asString()).isEqualTo("ok");
        assertThat(attack.path("footnote").asString()).isEqualTo("엔진 각주 attack.");
        assertThat(attack.path("attempt_count").asInt()).isEqualTo(1);
        assertThat(chapter(ev, "rivals").path("footnote").asString()).contains("r***");
        JsonNode done = ev.get(ev.size() - 1).data;
        assertThat(done.path("completed").asInt()).isEqualTo(8);
        assertThat(done.path("failed_chapters")).isEmpty();
        assertThat(done.path("meta").has("elapsed_ms")).isTrue();
    }

    @Test
    void 엔진이_받은_몸통은_7번_이하이고_rivals가_없고_식별자가_없다() throws Exception {
        get("/api/v1/comment/fullsecretuser?scope=heavy");

        assertThat(ENGINE.sectionBodies).hasSizeLessThanOrEqualTo(7).hasSize(7);
        for (String body : ENGINE.sectionBodies) {
            JsonNode n = FakeServers.JSON.readTree(body);
            assertThat(n.path("section").path("key").asString()).isNotEqualTo("rivals");
            assertThat(n.path("deadline_ms").asInt()).isBetween(1000, 60000);
            assertThat(body).doesNotContain("fullsecretuser").doesNotContain("r***")
                    .doesNotContain("updated_at").doesNotContain("username");
        }
    }

    @Test
    void 엔진이_status_failed로_답한_챕터만_failed() throws Exception {
        ENGINE.failSectionKey = "attack";

        List<Event> ev = events(get("/api/v1/comment/fulluser?scope=heavy").body());

        JsonNode attack = chapter(ev, "attack");
        assertThat(attack.path("status").asString()).isEqualTo("failed");
        assertThat(attack.has("footnote")).isFalse();
        assertThat(ev.get(ev.size() - 1).data.path("failed_chapters").toString()).isEqualTo("[\"attack\"]");
        assertThat(chapter(ev, "defense").path("status").asString()).isEqualTo("ok");
    }

    @Test
    void 엔진이_닫히면_7챕터_failed와_rivals_ok와_done이고_통계는_200() throws Exception {
        ENGINE.stop();
        try {
            List<Event> ev = events(get("/api/v1/comment/fulluser?scope=heavy").body());

            assertThat(names(ev).get(names(ev).size() - 1)).isEqualTo("done");
            assertThat(chapter(ev, "rivals").path("status").asString()).isEqualTo("ok");
            for (String id : List.of("tr_trend", "playstyle", "attack", "defense", "strength_split", "comeback_rate", "session_vs_slope")) {
                assertThat(chapter(ev, id).path("status").asString()).as(id).isEqualTo("failed");
            }
            assertThat(ev.get(ev.size() - 1).data.path("completed").asInt()).isEqualTo(1);
            assertThat(get("/api/v1/stats/fulluser").statusCode()).isEqualTo(200);
        } finally {
            ENGINE.start(ENGINE_PORT);
        }
    }

    @Test
    void 통계가_404면_error_하나_후_닫히고_엔진을_부르지_않는다() throws Exception {
        List<Event> ev = events(get("/api/v1/comment/nosuch?scope=heavy").body());

        assertThat(names(ev)).containsExactly("start", "error");
        assertThat(ev.get(1).data.path("error_code").asString()).isEqualTo("USER_NOT_FOUND");
        assertThat(ev.get(1).data.path("message").asString()).isEqualTo("존재하지 않는 TETR.IO 유저입니다");
        assertThat(ENGINE.sectionBodies).isEmpty();
    }

    @Test
    void analytics가_닫히면_error_TETRIO_API_UNAVAILABLE과_retry_after_seconds_5() throws Exception {
        analytics.stop(0);
        try {
            List<Event> ev = events(get("/api/v1/comment/fulluser?scope=heavy").body());

            assertThat(names(ev)).containsExactly("start", "error");
            assertThat(ev.get(1).data.path("error_code").asString()).isEqualTo("TETRIO_API_UNAVAILABLE");
            assertThat(ev.get(1).data.path("message").asString()).isEqualTo("일시적으로 조회할 수 없습니다, 잠시 후 다시 시도");
            assertThat(ev.get(1).data.path("retry_after_seconds").asInt()).isEqualTo(5);
            assertThat(ENGINE.sectionBodies).isEmpty();
        } finally {
            analytics = FakeServers.analytics(ANALYTICS_PORT);
        }
    }

    @Test
    void 헤더는_text_event_stream_no_cache_X_Accel_Buffering_no() throws Exception {
        HttpResponse<String> resp = get("/api/v1/comment/fulluser?scope=heavy");

        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/event-stream"));
        assertThat(resp.headers().firstValue("Cache-Control")).hasValue("no-cache");
        assertThat(resp.headers().firstValue("X-Accel-Buffering")).hasValue("no");
    }

    // ---- SSE 읽기 ----

    record Event(String name, String id, JsonNode data) {
    }

    /** Spring SseEmitter 형식 "event:이름\nid:…\ndata:{…}\n\n" — 주석 줄(": ping"·":ping")은 건너뜀 */
    static List<Event> events(String body) {
        List<Event> out = new ArrayList<>();
        for (String block : body.replace("\r\n", "\n").split("\n\n")) {
            String name = null;
            String id = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    name = line.substring(6).trim();
                } else if (line.startsWith("id:")) {
                    id = line.substring(3).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5));
                }
            }
            if (name != null) {
                out.add(new Event(name, id, FakeServers.JSON.readTree(data.toString())));
            }
        }
        return out;
    }

    static List<String> names(List<Event> ev) {
        return ev.stream().map(Event::name).toList();
    }

    static JsonNode chapter(List<Event> ev, String id) {
        return ev.stream().filter(e -> e.name.equals("chapter") && e.data.path("chapter_id").asString().equals(id))
                .findFirst().orElseThrow(() -> new AssertionError("챕터 없음: " + id)).data;
    }

    private HttpResponse<String> get(String pathAndQuery) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pathAndQuery))
                        .timeout(Duration.ofSeconds(30)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
