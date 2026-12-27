package com.finesse.chess.calc.collector;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lichess 공개 API 호출 두 개 (설계서 3.1절).
 * <ul>
 *   <li>유저 조회 → {@link LichessUser}</li>
 *   <li>게임 내보내기(NDJSON 스트림) → {@link LichessGame} 목록. 한 줄씩 읽는다</li>
 * </ul>
 * 실패는 {@link LichessException} 세 가지로만 나간다.
 * <ul>
 *   <li>429 → 기다리지 않고 바로 {@link LichessException.RateLimited}(60초). 화면 요청 안에서 1분을 기다리지 않으려고
 *       설계서(1분 대기 후 다시 시도)와 달리 호출한 쪽에 넘긴다</li>
 *   <li>연결 실패·5xx → 최대 3번(지수 백오프), 그래도 안 되면 {@link LichessException.Unavailable}. 시간 초과는 다시 시도하지 않는다</li>
 *   <li>같은 IP에서 스트림을 동시에 여러 개 열지 않는다 — 호출 전체를 한 번에 하나만 내보낸다(설계서 LichessRateLimiter).
 *       줄에서 {@code queueTimeout}보다 오래 기다리면 {@link LichessException.RateLimited}(5초)</li>
 * </ul>
 * 토큰은 선택. 쓰면 환경 변수로만 준다(커밋 금지).
 */
public class LichessClient {

    private static final Logger log = LoggerFactory.getLogger(LichessClient.class);

    /** Lichess는 User-Agent 없는 요청을 막거나 제한할 수 있다 */
    static final String USER_AGENT = "CommentEngine-chess-chip/0.2";
    static final int RATE_LIMIT_RETRY_AFTER_SECONDS = 60;
    static final int BUSY_RETRY_AFTER_SECONDS = 5;
    static final int MAX_ATTEMPTS = 3;

    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final String baseUrl;
    private final Duration userTimeout;
    private final Duration gamesTimeout;
    private final Duration queueTimeout;
    private final Duration backoff;
    private final String token;
    private final HttpClient http;
    private final Semaphore oneAtATime = new Semaphore(1, true);

    /**
     * @param userTimeout  유저 조회 전체 시간
     * @param gamesTimeout 게임 스트림 전체 시간 (300판이면 익명 약 15초)
     * @param queueTimeout 앞 호출이 끝나기를 기다리는 최대 시간
     * @param backoff      첫 다시 시도 전 대기 (다음은 두 배)
     * @param token        Lichess 개인 토큰. 없으면 null
     */
    public LichessClient(String baseUrl, Duration connectTimeout, Duration userTimeout, Duration gamesTimeout,
                         Duration queueTimeout, Duration backoff, String token) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.userTimeout = userTimeout;
        this.gamesTimeout = gamesTimeout;
        this.queueTimeout = queueTimeout;
        this.backoff = backoff;
        this.token = token == null || token.isBlank() ? null : token.trim();
        // JVM 프록시 설정(-Dhttps.proxyHost 등)이 있으면 따른다. 없으면 바로 연결 (ProxySelector 기본값)
        this.http = HttpClient.newBuilder().connectTimeout(connectTimeout).proxy(ProxySelector.getDefault()).build();
    }

    /** 호출 1 — 계정 상태와 시간 규칙별 레이팅. 닫힌 계정은 {@link LichessException.NotFound} */
    public LichessUser fetchUser(String username) {
        String url = baseUrl + "/api/user/" + encode(username);
        LichessUser user = queued(() -> send(url, userTimeout, "application/json", body -> {
            try {
                return JSON.readValue(String.join("\n", body.toList()), LichessUser.class);
            } catch (JacksonException e) {
                throw new LichessException.Unavailable("Lichess 유저 응답 형식이 다릅니다", e);
            }
        }));
        if (user == null || user.closed()) {
            throw new LichessException.NotFound("닫힌 계정입니다");
        }
        return user;
    }

    /**
     * 호출 2 — 레이팅 표준 게임, 최신순, 최대 {@code max}판. 한 줄씩 읽어 게임으로 바꾼다.
     *
     * @param sinceMs 이 시각(ms) 뒤에 시작한 게임만 (1년 컷오프)
     */
    public List<LichessGame> fetchGames(String username, String perf, long sinceMs, int max) {
        String url = baseUrl + "/api/games/user/" + encode(username)
                + "?rated=true&perfType=" + encode(perf) + "&since=" + sinceMs + "&max=" + max
                + "&finished=true&sort=dateDesc&moves=true&clocks=true&evals=true&accuracy=true"
                + "&opening=true&division=true";
        return queued(() -> send(url, gamesTimeout, "application/x-ndjson", lines -> {
            List<LichessGame> games = new ArrayList<>();
            lines.filter(line -> !line.isBlank()).forEach(line -> {
                try {
                    games.add(JSON.readValue(line, LichessGame.class));
                } catch (JacksonException e) {
                    throw new LichessException.Unavailable("Lichess 게임 응답 형식이 다릅니다", e);
                }
            });
            return games;
        }));
    }

    private interface Reader<T> {
        T read(Stream<String> lines);
    }

    private interface Call<T> {
        T run();
    }

    private <T> T queued(Call<T> call) {
        boolean acquired;
        try {
            acquired = oneAtATime.tryAcquire(queueTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LichessException.Unavailable("Lichess 호출을 기다리다 중단됨", e);
        }
        if (!acquired) {
            throw new LichessException.RateLimited("Lichess 호출이 밀려 있습니다", BUSY_RETRY_AFTER_SECONDS);
        }
        try {
            return call.run();
        } finally {
            oneAtATime.release();
        }
    }

    private <T> T send(String url, Duration timeout, String accept, Reader<T> reader) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Accept", accept)
                .header("User-Agent", USER_AGENT)
                .GET();
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        HttpRequest request = b.build();
        LichessException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<Stream<String>> r = http.send(request, HttpResponse.BodyHandlers.ofLines());
                int status = r.statusCode();
                if (status == 200) {
                    try (Stream<String> lines = r.body()) {
                        return reader.read(lines);
                    } catch (java.io.UncheckedIOException e) {
                        if (e.getCause() instanceof HttpTimeoutException) {
                            throw new LichessException.Unavailable("Lichess 응답 시간 초과", e);
                        }
                        last = new LichessException.Unavailable("Lichess 응답을 읽다 끊김", e);
                        continue;
                    }
                }
                r.body().close();
                if (status == 404) {
                    throw new LichessException.NotFound("유저를 찾을 수 없습니다");
                }
                if (status == 429) {
                    throw new LichessException.RateLimited("Lichess 요청 제한에 걸렸습니다", RATE_LIMIT_RETRY_AFTER_SECONDS);
                }
                last = new LichessException.Unavailable("Lichess 응답 " + status, null);
                if (status < 500) {
                    throw last; // 4xx는 다시 불러도 같다
                }
            } catch (HttpTimeoutException e) {
                throw new LichessException.Unavailable("Lichess 응답 시간 초과", e);
            } catch (IOException e) {
                last = new LichessException.Unavailable("Lichess 연결 실패: " + e.getClass().getSimpleName(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LichessException.Unavailable("Lichess 호출 중단", e);
            }
            if (attempt < MAX_ATTEMPTS) {
                log.warn("Lichess 호출 실패, 다시 시도 {}/{}: {}", attempt, MAX_ATTEMPTS - 1, last.getMessage());
                sleep(backoff.multipliedBy(1L << (attempt - 1)));
            }
        }
        throw last;
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LichessException.Unavailable("Lichess 다시 시도 대기 중단", e);
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
