package com.commentengine.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * gateway 헬스에 하위 서비스 상태가 모이는지 ({@link HealthCheckConfiguration}).
 * 시험마다 {@code app.health} 주소가 달라서, 가짜 서비스(JDK HttpServer)를 띄우고 gateway를 그 주소로 직접 띄운다.
 * 실제 칩 폴더(chips/)는 읽지 않는다 — 시험용 칩(src/test/resources/chips)에는 {@code app.health}가 없다.
 */
class GatewayHealthTests {

    private final List<HttpServer> fakes = new ArrayList<>();
    private final List<ConfigurableApplicationContext> gateways = new ArrayList<>();
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @AfterEach
    void stop() {
        gateways.forEach(ConfigurableApplicationContext::close);
        fakes.forEach(f -> f.stop(0));
    }

    @Test
    void 모두_UP이면_200이고_이름마다_UP() throws Exception {
        int port = gateway(Map.of(
                "a-api", fake("{\"status\":\"UP\"}", 0),
                "b-api", fake("{\"status\":\"UP\"}", 0)));

        HttpResponse<String> r = get(port, "/actuator/health");
        JsonNode services = services(r);

        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        assertThat(services.at("/a-api/status").asString()).isEqualTo("UP");
        assertThat(services.at("/b-api/status").asString()).isEqualTo("UP");
    }

    @Test
    void 하나가_DOWN이면_503이고_그_이름만_DOWN() throws Exception {
        int port = gateway(Map.of(
                "a-api", fake("{\"status\":\"UP\"}", 0),
                "b-api", fake("{\"status\":\"DOWN\"}", 0)));

        HttpResponse<String> r = get(port, "/actuator/health");
        JsonNode services = services(r);

        assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
        assertThat(json(r).at("/status").asString()).isEqualTo("DOWN");
        assertThat(services.at("/a-api/status").asString()).isEqualTo("UP");
        assertThat(services.at("/b-api/status").asString()).isEqualTo("DOWN");
        assertThat(services.at("/b-api/details/status").asString()).isEqualTo("DOWN");
    }

    @Test
    void 닫힌_포트면_503이고_오류_내용이_details에() throws Exception {
        int port = gateway(Map.of(
                "a-api", fake("{\"status\":\"UP\"}", 0),
                "closed-api", "http://127.0.0.1:" + closedPort() + "/actuator/health"));

        HttpResponse<String> r = get(port, "/actuator/health");
        JsonNode closed = services(r).at("/closed-api");

        assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
        assertThat(closed.at("/status").asString()).isEqualTo("DOWN");
        assertThat(closed.at("/details/error").asString()).isNotBlank();
    }

    @Test
    void 하나가_4초_뒤에_답하면_기다리지_않고_3초_남짓에_503() throws Exception {
        int port = gateway(Map.of(
                "a-api", fake("{\"status\":\"UP\"}", 0),
                "slow-api", fake("{\"status\":\"UP\"}", 4000)));

        long start = System.nanoTime();
        HttpResponse<String> r = get(port, "/actuator/health");
        Duration took = Duration.ofNanos(System.nanoTime() - start);

        assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
        assertThat(services(r).at("/slow-api/status").asString()).isEqualTo("DOWN");
        assertThat(services(r).at("/a-api/status").asString()).isEqualTo("UP");
        assertThat(took).isLessThan(Duration.ofMillis(3800));   // 3초 제한 + 여유. 4초를 기다리지 않음
    }

    @Test
    void status가_ok여도_UP() throws Exception {
        int port = gateway(Map.of(
                "lower-api", fake("{\"status\":\"ok\"}", 0),
                "upper-api", fake("{\"status\":\"OK\"}", 0)));

        HttpResponse<String> r = get(port, "/actuator/health");

        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        assertThat(services(r).at("/lower-api/status").asString()).isEqualTo("UP");
        assertThat(services(r).at("/upper-api/status").asString()).isEqualTo("UP");
    }

    @Test
    void 회로가_열린_CIRCUIT_OPEN은_200이어도_DOWN() throws Exception {
        int port = gateway(Map.of("open-api", fake("{\"status\":\"CIRCUIT_OPEN\"}", 0)));

        HttpResponse<String> r = get(port, "/actuator/health");
        JsonNode open = services(r).at("/open-api");

        assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
        assertThat(open.at("/status").asString()).isEqualTo("DOWN");
        assertThat(open.at("/details/status").asString()).isEqualTo("CIRCUIT_OPEN");
        assertThat(open.at("/details/http").asInt()).isEqualTo(200);
    }

    @Test
    void app_health가_없으면_오류_없이_뜨고_200() throws Exception {
        int port = gateway(Map.of());

        HttpResponse<String> r = get(port, "/actuator/health");

        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        assertThat(json(r).at("/status").asString()).isEqualTo("UP");
    }

    @Test
    void readiness는_하위가_DOWN이어도_200() throws Exception {
        int port = gateway(Map.of("down-api", fake("{\"status\":\"DOWN\"}", 0)));

        assertThat(get(port, "/actuator/health").statusCode()).isEqualTo(503);
        HttpResponse<String> readiness = get(port, "/actuator/health/readiness");
        assertThat(readiness.statusCode()).as(readiness.body()).isEqualTo(200);
        assertThat(json(readiness).at("/status").asString()).isEqualTo("UP");
    }

    /** gateway를 띄우고 포트를 돌려준다. health: 이름 → 헬스 주소 */
    private int gateway(Map<String, String> health) {
        List<String> props = new ArrayList<>(List.of(
                "CHIPS_DIR=src/test/resources/chips",
                "server.port=0",
                // 컨테이너(docker 프로필)처럼 readiness를 켠다
                "management.endpoint.health.probes.enabled=true"));
        health.forEach((name, url) -> props.add("app.health." + name + "=" + url));
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(GatewayApplication.class)
                .properties(props.toArray(String[]::new))
                .run();
        gateways.add(ctx);
        return Integer.parseInt(ctx.getEnvironment().getProperty("local.server.port"));
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(20)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static JsonNode json(HttpResponse<String> r) {
        return JsonMapper.builder().build().readTree(r.body());
    }

    private static JsonNode services(HttpResponse<String> r) {
        return json(r).at("/components/services/components");
    }

    /** /actuator/health 에 delayMs 뒤 200 + json 으로 답하는 가짜 서비스. 주소를 돌려준다 */
    private String fake(String json, long delayMs) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/actuator/health", ex -> {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = ex.getResponseBody()) {
                    out.write(bytes);
                } catch (IOException ignored) {
                    // gateway가 3초에서 먼저 끊음
                }
            });
            server.start();
            fakes.add(server);
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/actuator/health";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 아무도 듣지 않는 포트 */
    private static int closedPort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }
}
