package com.finesse.chess.calc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finesse.chess.calc.collector.LichessClient;
import com.finesse.chess.calc.collector.LichessException;
import com.finesse.chess.calc.collector.LichessGame;
import com.finesse.chess.calc.collector.LichessUser;
import com.finesse.chess.calc.preprocess.GameFilter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 가짜 Lichess(JDK HttpServer)로 호출·파싱·에러 변환을 본다 (설계서 9장 2단계) */
class LichessClientTest {

    HttpServer server;
    LichessClient client;
    final AtomicInteger userStatus = new AtomicInteger(200);
    final AtomicInteger failuresBeforeOk = new AtomicInteger(0);
    final AtomicInteger calls = new AtomicInteger();
    final AtomicReference<String> lastQuery = new AtomicReference<>();
    final AtomicReference<String> lastAccept = new AtomicReference<>();
    String userBody;

    @BeforeEach
    void start() throws IOException {
        userBody = resource("user.json");
        String games = resource("games.ndjson");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/user/", ex -> {
            calls.incrementAndGet();
            if (failuresBeforeOk.getAndDecrement() > 0) {
                reply(ex, 502, "bad gateway");
                return;
            }
            reply(ex, userStatus.get(), userBody);
        });
        server.createContext("/api/games/user/", ex -> {
            lastQuery.set(ex.getRequestURI().getRawQuery());
            lastAccept.set(ex.getRequestHeaders().getFirst("Accept"));
            reply(ex, 200, games);
        });
        server.start();
        client = new LichessClient("http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(2),
                Duration.ofSeconds(3), Duration.ofSeconds(5), Duration.ofSeconds(1), Duration.ofMillis(10), null);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void 유저_응답에서_시간_규칙별_레이팅만_읽는다() {
        LichessUser u = client.fetchUser("me");
        assertThat(u.games("blitz")).isEqualTo(120);
        assertThat(u.perf("blitz").rating()).isEqualTo(1712);
        assertThat(u.perf("bullet").prov()).isTrue();
        assertThat(u.perf("storm").rating()).isNull();
    }

    @Test
    void 게임은_NDJSON_한_줄씩_읽고_빈_줄은_건너뛴다() {
        List<LichessGame> gs = client.fetchGames("me", "blitz", 123L, 300);
        assertThat(gs).hasSize(2);
        LichessGame g = gs.getFirst();
        assertThat(g.players().black().analysis().accuracy()).isEqualTo(88);
        assertThat(g.analysis().get(2).mate()).isEqualTo(-3);
        assertThat(g.clocks()).hasSize(6);
        assertThat(GameFilter.reason(gs.get(1), "me")).isPresent();
        assertThat(lastAccept.get()).isEqualTo("application/x-ndjson");
        assertThat(lastQuery.get()).contains("perfType=blitz", "since=123", "max=300", "rated=true", "evals=true",
                "clocks=true", "accuracy=true");
    }

    @Test
    void 없는_유저_닫힌_계정은_NotFound() {
        userStatus.set(404);
        assertThatThrownBy(() -> client.fetchUser("me")).isInstanceOf(LichessException.NotFound.class);
        userStatus.set(200);
        userBody = "{\"id\":\"me\",\"disabled\":true}";
        assertThatThrownBy(() -> client.fetchUser("me")).isInstanceOf(LichessException.NotFound.class);
    }

    @Test
    void 요청_제한은_기다리지_않고_60초() {
        userStatus.set(429);
        assertThatThrownBy(() -> client.fetchUser("me"))
                .isInstanceOfSatisfying(LichessException.RateLimited.class, e -> assertThat(e.retryAfterSeconds()).isEqualTo(60));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void 오류_5xx는_세_번까지_부르고_안_되면_Unavailable() {
        failuresBeforeOk.set(2);
        assertThat(client.fetchUser("me").games("blitz")).isEqualTo(120);
        assertThat(calls.get()).isEqualTo(3);

        calls.set(0);
        failuresBeforeOk.set(5);
        assertThatThrownBy(() -> client.fetchUser("me")).isInstanceOf(LichessException.Unavailable.class);
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void 형식이_다르면_Unavailable() {
        userBody = "not json";
        assertThatThrownBy(() -> client.fetchUser("me")).isInstanceOf(LichessException.Unavailable.class);
    }

    static String resource(String name) throws IOException {
        try (InputStream in = LichessClientTest.class.getResourceAsStream("/lichess/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }
}
