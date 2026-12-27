package com.finesse.composite;

import com.sun.net.httpserver.HttpServer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 시험용 가짜 생성 서버 (POST /v1/generate). 독립 앱은 엔진이 앱 안에 있으므로, 칩 시험의 가짜 엔진 대신 엔진이 부르는
 * 생성 서버를 가짜로 둔다. 200이면 엔진 검사에 떨어지는 문장(영어·숫자 섞임)을 준다.
 */
final class FakeGen {

    final AtomicInteger status = new AtomicInteger(200);
    final AtomicInteger calls = new AtomicInteger();
    final List<String> bodies = new CopyOnWriteArrayList<>();
    final int port = FakeServers.closedPort();
    private HttpServer server;

    void start() {
        server = FakeServers.start(port, ex -> {
            calls.incrementAndGet();
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int s = status.get();
            FakeServers.reply(ex, s, s == 200
                    ? "{\"text\":\"test sentence 123\",\"finish_reason\":\"stop\",\"elapsed_ms\":1}"
                    : "{\"detail\":\"" + s + "\"}");
        });
    }

    void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    void reset() {
        status.set(200);
        calls.set(0);
        bodies.clear();
    }

    String url() {
        return "http://127.0.0.1:" + port;
    }
}
