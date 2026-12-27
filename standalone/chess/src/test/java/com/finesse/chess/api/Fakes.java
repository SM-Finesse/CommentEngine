package com.finesse.chess.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.json.JsonMapper;

/** 시험용 가짜 Lichess와 가짜 생성 서버 (JDK HttpServer). 유저 id는 가명뿐 — 실제 닉네임은 쓰지 않는다 */
final class Fakes {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final long T0 = 1_766_000_000_000L;

    private Fakes() {
    }

    // ---------------- 가짜 Lichess ----------------

    static final AtomicInteger userCalls = new AtomicInteger();
    static final AtomicInteger gamesCalls = new AtomicInteger();

    /**
     * 유저명으로 답을 고른다: nosuch = 404, limited = 429, cold = blitz 5판, nogames = 판수 0, 그 밖 = blitz 40판
     * (본인 정확도가 크게 앞서고, 진 다음 판은 늘 이김).
     */
    static HttpServer lichess() {
        return start(0, ex -> {
            String path = ex.getRequestURI().getRawPath();
            String user = path.substring(path.lastIndexOf('/') + 1);
            if (path.startsWith("/api/user/")) {
                userCalls.incrementAndGet();
                switch (user) {
                    case "nosuch" -> reply(ex, 404, "{\"error\":\"Not found\"}");
                    case "limited" -> reply(ex, 429, "{}");
                    case "cold" -> reply(ex, 200, user(user, 5));
                    case "nogames" -> reply(ex, 200, "{\"id\":\"nogames\",\"perfs\":{}}");
                    default -> reply(ex, 200, user(user, 40));
                }
                return;
            }
            gamesCalls.incrementAndGet();
            reply(ex, 200, games(user, 40));
        });
    }

    static String user(String id, int blitzGames) {
        return """
                {"id":"%s","perfs":{"blitz":{"games":%d,"rating":1650,"rd":50,"prog":12,"prov":false}}}
                """.formatted(id, blitzGames);
    }

    /** n판 NDJSON — 최신순, 10분 간격, 승·패를 번갈아 (패 다음은 승), 모두 분석·시계 있음 */
    static String games(String me, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            boolean white = i % 2 == 0;
            boolean win = i % 2 == 0;
            String myColor = white ? "white" : "black";
            String oppColor = white ? "black" : "white";
            String winner = win ? myColor : oppColor;
            long created = T0 - i * 600_000L;
            String mine = "{\"user\":{\"id\":\"%s\"},\"rating\":%d,\"ratingDiff\":%d,\"analysis\":{\"inaccuracy\":1,\"mistake\":0,\"blunder\":0,\"acpl\":20,\"accuracy\":95}}"
                    .formatted(me, 1600 + i, win ? 6 : -6);
            String opp = "{\"user\":{\"id\":\"opp%d\"},\"rating\":%d,\"ratingDiff\":0,\"analysis\":{\"inaccuracy\":3,\"mistake\":2,\"blunder\":1,\"acpl\":45,\"accuracy\":72}}"
                    .formatted(i % 7, 1550 + 5 * i);
            String players = white ? "{\"white\":%s,\"black\":%s}".formatted(mine, opp) : "{\"white\":%s,\"black\":%s}".formatted(opp, mine);
            sb.append("""
                    {"id":"g%03d","rated":true,"variant":"standard","speed":"blitz","perf":"blitz","createdAt":%d,"lastMoveAt":%d,"status":"resign","winner":"%s","players":%s,"opening":{"eco":"C50","name":"Italian Game: Two Knights","ply":6},"moves":"e4 e5 Nf3 Nc6 Bc4 Nf6 d3 Be7","clock":{"initial":180,"increment":2,"totalTime":260},"clocks":[18000,18000,17000,16000,15000,9000,14000,5000]}
                    """.formatted(i, created, created + 300_000L, winner, players).strip()).append('\n');
        }
        return sb.toString();
    }

    // ---------------- 가짜 생성 서버 (POST /v1/generate) ----------------
    // 독립 앱은 엔진이 앱 안에 있으므로, 칩 시험의 가짜 엔진 대신 엔진이 부르는 생성 서버를 가짜로 둔다

    /** 200 = 엔진 검사에 떨어지는 문장(영어·숫자 섞임)을 준다, 그 밖은 그 상태 코드 */
    static final AtomicInteger genStatus = new AtomicInteger(200);
    static final AtomicInteger genCalls = new AtomicInteger();
    static final List<String> genBodies = new ArrayList<>();

    static HttpServer gen(int port) {
        return start(port, ex -> {
            genCalls.incrementAndGet();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (genBodies) {
                genBodies.add(body);
            }
            int status = genStatus.get();
            if (status == 200) {
                reply(ex, 200, "{\"text\":\"test sentence 123\",\"finish_reason\":\"stop\",\"elapsed_ms\":1}");
            } else {
                reply(ex, status, "{\"detail\":\"" + status + "\"}");
            }
        });
    }

    static void resetGen() {
        genStatus.set(200);
        genCalls.set(0);
        synchronized (genBodies) {
            genBodies.clear();
        }
    }

    // ---------------- 공통 ----------------

    interface Handler {
        void handle(HttpExchange ex) throws IOException;
    }

    static HttpServer start(int port, Handler h) {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            s.createContext("/", ex -> {
                try {
                    h.handle(ex);
                } catch (RuntimeException e) {
                    reply(ex, 500, "{}");
                }
            });
            s.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            s.start();
            return s;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    /** 아무도 듣지 않는 포트 */
    static int closedPort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
