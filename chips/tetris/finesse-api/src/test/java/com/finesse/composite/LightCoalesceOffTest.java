package com.finesse.composite;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 측정용 스위치 light.cache.coalesce=false — 같은 유저 요청이 합쳐지지도, 남지도 않고 요청마다 엔진에 간다.
 * 기본값(true)에서 합치고 남기는 것은 {@link LightCommentFlowTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "light.cache.coalesce=false",
        "resilience4j.retry.instances.engine.wait-duration=100ms",
        "resilience4j.retry.instances.analytics.wait-duration=100ms"})
class LightCoalesceOffTest {

    static final HttpServer ANALYTICS = FakeServers.analytics();
    static final FakeServers.Engine ENGINE = new FakeServers.Engine();

    static {
        ENGINE.start(0);
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("analytics.base-url", () -> "http://127.0.0.1:" + ANALYTICS.getAddress().getPort());
        r.add("engine.base-url", () -> "http://127.0.0.1:" + ENGINE.port());
    }

    @AfterAll
    static void stop() {
        ANALYTICS.stop(0);
        ENGINE.stop();
    }

    @Value("${local.server.port}")
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        ENGINE.reset();
        FakeServers.updatedAt = "2026-11-24T09:00:00Z";
    }

    @Test
    void 남길_수_있는_응답도_남기지_않아_두_번째에도_엔진을_부른다() throws Exception {
        assertThat(get().statusCode()).isEqualTo(200);
        assertThat(get().statusCode()).isEqualTo(200);
        assertThat(ENGINE.hits.get()).isEqualTo(2);
    }

    @Test
    void 같은_유저_동시_요청도_요청마다_엔진을_부른다() throws Exception {
        int n = 8;
        List<CompletableFuture<HttpResponse<String>>> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            all.add(client.sendAsync(request(), HttpResponse.BodyHandlers.ofString()));
        }
        for (CompletableFuture<HttpResponse<String>> f : all) {
            assertThat(f.get().statusCode()).isEqualTo(200);
        }
        assertThat(ENGINE.hits.get()).isEqualTo(n);
    }

    private HttpResponse<String> get() throws Exception {
        return client.send(request(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request() {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/comment/abc?scope=light")).GET().build();
    }
}
