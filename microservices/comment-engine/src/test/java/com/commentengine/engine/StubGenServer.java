package com.commentengine.engine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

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

    final AtomicInteger received = new AtomicInteger();
    final AtomicInteger maxInFlight = new AtomicInteger();
    volatile String lastBody;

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
        lastBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        received.incrementAndGet();
        maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
        try {
            if (delayMs > 0) {
                Thread.sleep(delayMs);
            }
            int code = status;
            String body = code == 200
                    ? (rawBody != null ? rawBody : "{\"text\":\"" + text + "\",\"finish_reason\":\"stop\",\"elapsed_ms\":1}")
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
