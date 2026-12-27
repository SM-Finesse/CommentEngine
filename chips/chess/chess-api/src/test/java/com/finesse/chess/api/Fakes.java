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
import java.util.concurrent.atomic.AtomicReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 시험용 가짜 Lichess와 가짜 comment-engine (JDK HttpServer). 유저 id는 가명뿐 — 실제 닉네임은 쓰지 않는다 */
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

    // ---------------- 가짜 comment-engine ----------------

    /** ok = 항목마다 문장, failed = 모두 failed + 요약 null, 그 밖은 그 상태 코드로 에러 */
    static final AtomicReference<String> engineMode = new AtomicReference<>("ok");
    static final AtomicInteger engineCalls = new AtomicInteger();
    static final List<JsonNode> engineBodies = new ArrayList<>();

    static HttpServer engine(int port) {
        return start(port, ex -> {
            engineCalls.incrementAndGet();
            JsonNode body = JSON.readTree(ex.getRequestBody().readAllBytes());
            synchronized (engineBodies) {
                engineBodies.add(body);
            }
            String mode = engineMode.get();
            switch (mode) {
                case "ok", "failed" -> {
                    StringBuilder items = new StringBuilder();
                    StringBuilder failed = new StringBuilder();
                    for (JsonNode it : body.path("items")) {
                        String key = it.path("key").asString();
                        if (!items.isEmpty()) {
                            items.append(',');
                            failed.append(',');
                        }
                        items.append("{\"key\":\"%s\",\"sentence\":%s,\"attempts\":2}".formatted(key,
                                "ok".equals(mode) ? "\"엔진 문장 " + key + ".\"" : "null"));
                        failed.append('"').append(key).append('"');
                    }
                    reply(ex, 200, """
                            {"summary":%s,"items":[%s],"failed":[%s],"checks":{},"versions":{"prompt":"p","model":"m"}}
                            """.formatted("ok".equals(mode) ? "\"엔진 요약.\"" : "null", items, "ok".equals(mode) ? "" : failed));
                }
                case "503" -> {
                    ex.getResponseHeaders().add("Retry-After", "7");
                    reply(ex, 503, "{\"error_code\":\"LLM_UNAVAILABLE\",\"message\":\"busy\"}");
                }
                case "504" -> reply(ex, 504, "{\"error_code\":\"LLM_TIMEOUT\",\"message\":\"late\"}");
                default -> reply(ex, 400, "{\"error_code\":\"INVALID_PAYLOAD\",\"message\":\"bad\"}");
            }
        });
    }

    static void resetEngine() {
        engineMode.set("ok");
        engineCalls.set(0);
        synchronized (engineBodies) {
            engineBodies.clear();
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
