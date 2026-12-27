package com.finesse.chess.api;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 측정용 스위치 light.cache.coalesce=false — 같은 유저 요청이 합쳐지지도, 남지도 않고 요청마다 엔진에 간다
 * (테트리스 칩 LightCoalesceOffTest와 같은 확인). 기본값(true)에서 남기는 것은 {@link ChessApiFlowTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "light.cache.coalesce=false", "lichess.backoff=10ms"})
class CoalesceOffTest {

    static final HttpServer LICHESS = Fakes.lichess();
    static final int ENGINE_PORT = Fakes.closedPort();
    static final HttpServer ENGINE = Fakes.engine(ENGINE_PORT);

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("lichess.base-url", () -> "http://127.0.0.1:" + LICHESS.getAddress().getPort());
        r.add("engine.base-url", () -> "http://127.0.0.1:" + ENGINE_PORT);
    }

    @AfterAll
    static void stopAll() {
        LICHESS.stop(0);
        ENGINE.stop(0);
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    StatsService stats;

    final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        Fakes.resetEngine();
        stats.clear();
    }

    HttpRequest request() {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/chess/api/comment/player_a")).build();
    }

    @Test
    void 남길_수_있는_응답도_남기지_않아_두_번째에도_엔진을_부른다() throws Exception {
        assertThat(http.send(request(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        assertThat(http.send(request(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        assertThat(Fakes.engineCalls.get()).isEqualTo(2);
    }

    @Test
    void 같은_유저_동시_요청도_요청마다_엔진을_부른다() throws Exception {
        http.send(request(), HttpResponse.BodyHandlers.ofString()); // 통계 캐시를 먼저 채운다 (통계 합치기는 스위치와 무관)
        Fakes.resetEngine();
        int n = 8;
        List<CompletableFuture<HttpResponse<String>>> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            all.add(http.sendAsync(request(), HttpResponse.BodyHandlers.ofString()));
        }
        for (CompletableFuture<HttpResponse<String>> f : all) {
            assertThat(f.get().statusCode()).isEqualTo(200);
        }
        assertThat(Fakes.engineCalls.get()).isEqualTo(n);
    }
}
