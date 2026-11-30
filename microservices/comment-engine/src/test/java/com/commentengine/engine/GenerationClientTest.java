package com.commentengine.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.commentengine.util.ErrorCode;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GenerationClientTest {

    private static final List<Message> MESSAGES = List.of(Message.system("규칙"), Message.user("평균 점수"));
    private static final Decoding DECODING = new Decoding(0.4, 0.9, 119);

    private final List<StubGenServer> stubs = new ArrayList<>();

    @AfterEach
    void tearDown() {
        stubs.forEach(StubGenServer::close);
    }

    private StubGenServer stub() throws IOException {
        StubGenServer s = new StubGenServer();
        stubs.add(s);
        return s;
    }

    /** 아무도 듣지 않는 주소 (연결이 안 되는 서버) */
    private static String closedServer() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return "http://127.0.0.1:" + socket.getLocalPort();
        }
    }

    private static GenerationClient client(long excludeSeconds, String... servers) {
        return new GenerationClient(new GenerationSettings(List.of(servers), Duration.ofMillis(500),
                Duration.ofSeconds(10), Duration.ofSeconds(excludeSeconds), 3, 1));
    }

    private static GenerationClient client(String... servers) {
        return client(30, servers);
    }

    private static Instant in(Duration d) {
        return Instant.now().plus(d);
    }

    private static Generated generate(GenerationClient client) {
        return client.generate(GenerationKind.LIGHT, MESSAGES, DECODING, in(Duration.ofSeconds(10)));
    }

    private static EngineFailure failure(GenerationClient client, Instant deadline) {
        return catchThrowableOfType(EngineFailure.class,
                () -> client.generate(GenerationKind.LIGHT, MESSAGES, DECODING, deadline));
    }

    @Test
    void 서버_2대를_차례로_부른다() throws Exception {
        StubGenServer a = stub();
        StubGenServer b = stub();
        GenerationClient client = client(a.url(), b.url());

        List<String> order = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Generated g = generate(client);
            assertThat(g.text()).isEqualTo("시험 문장입니다");
            assertThat(g.tries()).isEqualTo(1);
            order.add(g.server());
        }

        assertThat(order).containsExactly(a.url(), b.url(), a.url(), b.url());
    }

    @Test
    void 연결이_안_되는_서버는_빼_두고_다음_서버가_답한다() throws Exception {
        String down = closedServer();
        StubGenServer b = stub();
        GenerationClient client = client(1, down, b.url());

        Generated first = generate(client);
        assertThat(first.server()).isEqualTo(b.url());
        assertThat(first.tries()).isEqualTo(2);

        // 곧바로 다시 부르면 빠진 서버를 건너뛴다
        long t0 = System.nanoTime();
        for (int i = 0; i < 2; i++) {
            Generated g = generate(client);
            assertThat(g.server()).isEqualTo(b.url());
            assertThat(g.tries()).isEqualTo(1);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofMillis(400));

        // 빼 두는 시간(1초)이 지나면 다시 두드린다 — 두 번 중 한 번은 그 서버부터 가서 2번 만에 답한다
        Thread.sleep(1100);
        int tries = generate(client).tries() + generate(client).tries();
        assertThat(tries).isEqualTo(3);
    }

    @Test
    void 바쁜_서버는_다음_서버로_넘기되_빼_두지_않는다() throws Exception {
        StubGenServer a = stub();
        StubGenServer b = stub();
        a.status = 503;
        GenerationClient client = client(a.url(), b.url());

        Generated first = generate(client);
        assertThat(first.server()).isEqualTo(b.url());
        assertThat(first.tries()).isEqualTo(2);

        // 차례가 다시 A — 빠져 있지 않으므로 A를 또 두드리고 B로 넘어간다
        Generated second = generate(client);
        assertThat(second.server()).isEqualTo(b.url());
        assertThat(second.tries()).isEqualTo(2);
        assertThat(a.received.get()).isEqualTo(2);
    }

    @Test
    void 세_번_다_실패하면_LLM_UNAVAILABLE과_Retry_After_30() throws Exception {
        StubGenServer a = stub();
        StubGenServer b = stub();
        StubGenServer c = stub();
        for (StubGenServer s : List.of(a, b, c)) {
            s.status = 503;
        }

        EngineFailure f = failure(client(a.url(), b.url(), c.url()), in(Duration.ofSeconds(10)));

        assertThat(f.code()).isEqualTo(ErrorCode.LLM_UNAVAILABLE);
        assertThat(f.retryAfterSeconds()).isEqualTo(30);
        assertThat(a.received.get() + b.received.get() + c.received.get()).isEqualTo(3);
    }

    @Test
    void 모든_서버가_빠져_있으면_보내지_않고_바로_LLM_UNAVAILABLE() throws Exception {
        GenerationClient client = client(closedServer());

        EngineFailure first = failure(client, in(Duration.ofSeconds(10)));
        assertThat(first.code()).isEqualTo(ErrorCode.LLM_UNAVAILABLE);

        long t0 = System.nanoTime();
        EngineFailure second = failure(client, in(Duration.ofSeconds(10)));
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofMillis(200));
        assertThat(second.code()).isEqualTo(ErrorCode.LLM_UNAVAILABLE);
        assertThat(second.retryAfterSeconds()).isBetween(1, 30);
    }

    @Test
    void 마감이_지나면_LLM_TIMEOUT으로_마감_안에_돌아온다() throws Exception {
        StubGenServer slow = stub();
        slow.delayMs = 2000;

        long t0 = System.nanoTime();
        EngineFailure f = failure(client(slow.url()), in(Duration.ofMillis(1500)));

        assertThat(f.code()).isEqualTo(ErrorCode.LLM_TIMEOUT);
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void 남은_시간이_1초_미만이면_보내지_않는다() throws Exception {
        StubGenServer a = stub();

        EngineFailure f = failure(client(a.url()), in(Duration.ofMillis(900)));

        assertThat(f.code()).isEqualTo(ErrorCode.LLM_TIMEOUT);
        assertThat(a.received.get()).isZero();
    }

    @Test
    void 형식_거절_422는_다시_보내지_않고_LLM_FORMAT() throws Exception {
        StubGenServer a = stub();
        StubGenServer b = stub();
        a.status = 422;
        b.status = 422;

        EngineFailure f = failure(client(a.url(), b.url()), in(Duration.ofSeconds(10)));

        assertThat(f.code()).isEqualTo(ErrorCode.LLM_FORMAT);
        assertThat(f.retryAfterSeconds()).isNull();
        assertThat(a.received.get() + b.received.get()).isEqualTo(1);
    }

    @Test
    void 보내는_몸통은_칸_4개뿐이다() throws Exception {
        StubGenServer a = stub();

        generate(client(a.url()));

        JsonNode body = JsonMapper.builder().build().readTree(a.lastBody);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("messages", "max_tokens", "temperature", "top_p");
        assertThat(body.get("max_tokens").asInt()).isEqualTo(119);
        assertThat(body.get("temperature").asDouble()).isEqualTo(0.4);
        assertThat(body.get("top_p").asDouble()).isEqualTo(0.9);
        assertThat(body.get("messages")).hasSize(2);
        assertThat(body.get("messages").get(0).propertyNames()).containsExactlyInAnyOrder("role", "content");
        assertThat(body.get("messages").get(0).get("role").asString()).isEqualTo("system");
        assertThat(body.get("messages").get(1).get("content").asString()).isEqualTo("평균 점수");
    }

    @Test
    void 같은_서버에는_한_번에_하나만_보낸다() throws Exception {
        StubGenServer a = stub();
        a.delayMs = 200;
        GenerationClient client = client(a.url());

        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<Generated>> calls = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                calls.add(pool.submit(() -> generate(client)));
            }
            for (Future<Generated> call : calls) {
                assertThat(call.get().text()).isEqualTo("시험 문장입니다");
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(a.received.get()).isEqualTo(3);
        assertThat(a.maxInFlight.get()).as("서버가 동시에 받은 수").isEqualTo(1);
    }

    @Test
    void 빈_문장은_정상으로_돌려준다() throws Exception {
        StubGenServer a = stub();
        a.text = "";

        Generated g = generate(client(a.url()));

        assertThat(g.text()).isEmpty();
        assertThat(g.tries()).isEqualTo(1);
    }

    @Test
    void 정상_코드인데_깨진_응답이면_다음_서버로() throws Exception {
        StubGenServer a = stub();
        StubGenServer b = stub();
        a.rawBody = "{not json";

        Generated g = generate(client(a.url(), b.url()));

        assertThat(g.server()).isEqualTo(b.url());
        assertThat(g.tries()).isEqualTo(2);
    }
}
