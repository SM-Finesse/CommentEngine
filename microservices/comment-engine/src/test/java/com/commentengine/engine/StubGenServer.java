package com.commentengine.engine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * 시험용 가짜 생성 서버. {@code POST /v1/generate}만 받고, 받은 횟수 · 마지막 몸통 · 동시에 받은 수의 최댓값을 기억한다.
 * (참고용 레포의 시험 StubGenServer 를 새 생성 규약에 맞춘 것)
 */
final class StubGenServer implements AutoCloseable {

    /** 답할 상태 코드 */
    volatile int status = 200;
    /** 200일 때 돌려줄 몸통. null이면 {"text": text, ...} */
    volatile String rawBody = null;
    volatile String text = "시험 문장입니다";
    /** 요청마다 이만큼 늦게 답한다 */
    volatile int delayMs = 0;
    /** null이 아니면 받은 몸통으로 돌려줄 문장을 고른다 (요청마다 다른 문장) */
    volatile Function<String, String> textFor = null;
    /** null이 아니면 받은 몸통으로 늦출 시간(ms)을 고른다 */
    volatile Function<String, Integer> delayFor = null;

    final AtomicInteger received = new AtomicInteger();
    final AtomicInteger maxInFlight = new AtomicInteger();
    final List<String> bodies = new CopyOnWriteArrayList<>();
    volatile String lastBody;

    /** 상태를 처음으로 되돌린다 (스프링 시험에서 메서드마다) */
    void reset() {
        status = 200;
        rawBody = null;
        text = "시험 문장입니다";
        delayMs = 0;
        textFor = null;
        delayFor = null;
        received.set(0);
        maxInFlight.set(0);
        bodies.clear();
        lastBody = null;
    }

    private final AtomicInteger inFlight = new AtomicInteger();
    private final HttpServer server;

    StubGenServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/generate", this::handle);
        server.setExecutor(Executors.newCachedThreadPool()); // 동시에 오면 동시에 받는다
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange ex) throws IOException {
        String request = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        lastBody = request;
        bodies.add(request);
        received.incrementAndGet();
        maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
        try {
            Function<String, Integer> delayChooser = delayFor;
            int delay = delayChooser != null ? delayChooser.apply(request) : delayMs;
            if (delay > 0) {
                Thread.sleep(delay);
            }
            int code = status;
            Function<String, String> textChooser = textFor;
            String reply = textChooser != null ? textChooser.apply(request) : text;
            String body = code == 200
                    ? (rawBody != null ? rawBody : "{\"text\":\"" + reply + "\",\"finish_reason\":\"stop\",\"elapsed_ms\":1}")
                    : "{\"detail\":\"" + code + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // 엔진이 시간 초과로 먼저 끊은 경우
        } finally {
            inFlight.decrementAndGet();
            ex.close();
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
