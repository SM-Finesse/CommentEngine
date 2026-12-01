package com.commentengine.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * gateway 응답 시간(response-timeout)이 SSE를 끊는지 확인 (조각 2 마무리 지침 3.1).
 * <p>
 * heavy(SSE)는 통계 + 챕터 마감으로 60초를 넘을 수 있다. 실제 60초를 기다리지 않게 응답 시간을 2초로 줄여 같은 원리로 본다.
 * 결과: 응답 시간은 "응답 전체"가 아니라 <b>"데이터가 오가지 않는 시간"</b>(줄 사이 시간)으로 동작한다.
 * 칩의 SSE 서비스는 10초마다 {@code : ping}을 보내므로(응답 시간 60초보다 짧음) 전체가 60초를 넘어도 끊기지 않는다 → 고칠 것 없음.
 * <ol>
 *   <li>줄 간격(1초) &lt; 응답 시간(2초) &lt; 전체(6초) → 끝까지 받음 (지침 3.1의 기대)</li>
 *   <li>대조: 줄 간격(3초)이 응답 시간보다 길면 → 끊김 (응답 시간이 실제로 걸려 있고, 줄 사이 시간 기준이라는 증거)</li>
 *   <li>대조: 헤더가 응답 시간보다 늦게 오면 → 504</li>
 * </ol>
 */
class GatewayStreamTimeoutTests {

    private HttpServer fake;
    private ConfigurableApplicationContext gateway;
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @AfterEach
    void stop() {
        if (gateway != null) {
            gateway.close();
        }
        if (fake != null) {
            fake.stop(0);
        }
    }

    @Test
    void 줄_간격이_응답_시간보다_짧으면_전체가_응답_시간보다_길어도_끝까지_받는다() throws Exception {
        int port = start(0, 6, Duration.ofSeconds(1));   // 1초마다 한 줄, 6초 동안

        long begin = System.nanoTime();
        HttpResponse<String> r = get(port);
        Duration took = Duration.ofNanos(System.nanoTime() - begin);

        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.body()).contains("data: 1\n", "data: 6\n", "event: done");
        assertThat(took).isGreaterThan(Duration.ofSeconds(5));   // 응답 시간 2초를 훨씬 넘겨 받음
    }

    @Test
    void 줄_사이가_응답_시간보다_길면_끊긴다() throws Exception {
        int port = start(0, 2, Duration.ofSeconds(3));   // 헤더는 바로, 줄은 3초마다 — 응답 시간 2초 초과

        // 화면에 아무것도 가기 전에 끊기면 504, 일부가 간 뒤면 연결째 끊김. 어느 쪽이든 done은 오지 않는다
        String body;
        try {
            body = get(port).body();
        } catch (IOException cut) {
            body = "";
        }
        assertThat(body).doesNotContain("event: done");
    }

    @Test
    void 헤더가_응답_시간보다_늦게_오면_504() throws Exception {
        int port = start(3000, 1, Duration.ZERO);   // 헤더를 3초 뒤에

        HttpResponse<String> r = get(port);

        assertThat(r.statusCode()).isEqualTo(504);
        assertThat(r.body()).doesNotContain("event: done");
    }

    /**
     * headerDelayMs 뒤에 헤더를 보내고, gap마다 "data: n" 한 줄씩 lines번 보낸 뒤 done을 보내는 가짜 SSE 서비스와
     * 응답 시간 2초인 gateway를 띄운다
     */
    private int start(long headerDelayMs, int lines, Duration gap) throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        fake.createContext("/", ex -> {
            try {
                Thread.sleep(headerDelayMs);
                ex.getResponseHeaders().add("Content-Type", "text/event-stream");
                ex.sendResponseHeaders(200, 0);   // 길이 모름 → chunked
            } catch (InterruptedException | IOException e) {
                return;   // gateway가 먼저 끊음 (대조 시험)
            }
            try (OutputStream out = ex.getResponseBody()) {
                for (int i = 1; i <= lines; i++) {
                    Thread.sleep(gap.toMillis());
                    out.write(("data: " + i + "\n\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                out.write("event: done\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // gateway가 먼저 끊음
            }
        });
        fake.start();

        gateway = new SpringApplicationBuilder(GatewayApplication.class)
                .properties(
                        "CHIPS_DIR=src/test/resources/chips",
                        "server.port=0",
                        "test.sample-api-url=http://127.0.0.1:" + fake.getAddress().getPort())
                // 실행 인자로 — properties()는 기본값이라 config-repo/gateway.yml 의 60초에 덮인다
                .run("--spring.cloud.gateway.server.webflux.httpclient.response-timeout=2s");
        return Integer.parseInt(gateway.getEnvironment().getProperty("local.server.port"));
    }

    private HttpResponse<String> get(int port) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/comment/someone?scope=heavy"))
                        .timeout(Duration.ofSeconds(30)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
