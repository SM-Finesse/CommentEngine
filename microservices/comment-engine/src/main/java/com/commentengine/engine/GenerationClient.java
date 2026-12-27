package com.commentengine.engine;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 생성 서버를 골라 {@code POST /v1/generate}를 부른다 (설계서 6장 3·4단계). 참고용 ServerGenerator를 새 생성 규약에 맞춘 것.
 * <ul>
 *   <li>라운드로빈. 연결이 안 된 서버는 exclude 동안 건너뛴다</li>
 *   <li>서버마다 {@link ServerGate} 하나 — 한 번에 permits개만 보내고, light가 section보다 먼저</li>
 *   <li>1회 제한 시간 = min(callTimeout, 남은 시간). 남은 시간이 1초 미만이면 보내지 않는다</li>
 *   <li>장애(연결 안 됨 · 503 · 시간 초과 · 깨진 응답 · 그 밖 4xx/5xx)면 다음 서버로, 모두 maxAttempts번</li>
 *   <li>422는 엔진이 몸통을 잘못 만든 것이라 다시 보내지 않는다</li>
 * </ul>
 * 검사 실패로는 다른 서버에 보내지 않는다 (그건 다시 만들기). 생성 서버가 어느 분야인지 모른다.
 */
public final class GenerationClient {

    private static final Logger log = LoggerFactory.getLogger(GenerationClient.class);
    private static final Logger promptLog = LoggerFactory.getLogger(MeasureSettings.PROMPT_LOGGER);
    private static final String PATH = "/v1/generate";
    /** 이보다 남은 시간이 짧으면 보내지 않는다 */
    private static final Duration MIN_REMAINING = Duration.ofSeconds(1);

    private final GenerationSettings settings;
    private final MeasureSettings measure;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();
    private final AtomicInteger cursor = new AtomicInteger();
    private final Map<String, Instant> excludedUntil = new ConcurrentHashMap<>();
    private final Map<String, ServerGate> gates = new ConcurrentHashMap<>();

    public GenerationClient(GenerationSettings settings) {
        this(settings, MeasureSettings.OFF);
    }

    /** @param measure 측정용 seed · 프롬프트 로그 (기본 {@link MeasureSettings#OFF}) */
    public GenerationClient(GenerationSettings settings, MeasureSettings measure) {
        this.settings = settings;
        this.measure = measure;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(settings.connectTimeout())
                .build();
    }

    /**
     * 생성한다.
     *
     * @return 생성 서버가 200으로 돌려준 문장. 빈 문자열도 그대로 돌려준다 (검사 FORMAT이 잡음)
     * @throws EngineFailure LLM_TIMEOUT · LLM_UNAVAILABLE(+Retry-After) · LLM_FORMAT
     */
    public Generated generate(GenerationKind kind, List<Message> messages, Decoding decoding, Instant deadline) {
        return generate(kind, messages, decoding, deadline, 1);
    }

    /**
     * 생성한다.
     *
     * @param write 몇 번째로 만드는지 (처음 1, 검사 실패로 다시 만들 때 2 · 3). 측정용 seed를 정할 때만 쓴다
     * @return 생성 서버가 200으로 돌려준 문장. 빈 문자열도 그대로 돌려준다 (검사 FORMAT이 잡음)
     * @throws EngineFailure LLM_TIMEOUT · LLM_UNAVAILABLE(+Retry-After) · LLM_FORMAT
     */
    public Generated generate(GenerationKind kind, List<Message> messages, Decoding decoding, Instant deadline,
                              int write) {
        String prompt = body(messages, decoding, null);
        Integer seed = measure.seedOn() ? measure.seedFor(prompt, write) : null;
        String body = seed == null ? prompt : body(messages, decoding, seed);
        if (measure.logPrompts()) {
            // 장애로 다른 서버에 다시 보낼 때는 같은 몸통이라 한 번만 남긴다
            promptLog.info("kind={} write={} seed={} sha256={} body={}",
                    kind, write, seed, MeasureSettings.sha256Hex(prompt), prompt);
        }
        boolean lastWasTimeout = false;
        for (int attempt = 1; attempt <= settings.maxAttempts(); attempt++) {
            if (remaining(deadline).compareTo(MIN_REMAINING) < 0) {
                throw EngineFailure.timeout("남은 시간이 1초 미만");
            }
            String server = pick();
            if (server == null) {
                int retryAfter = secondsUntilFirstReturn();
                log.warn("모든 생성 서버가 빠져 있음 -> {}초 뒤", retryAfter);
                throw EngineFailure.unavailable(retryAfter, "모든 생성 서버가 빠져 있음");
            }

            // 서버마다 한 번에 정해진 수만 보낸다. 줄에서 기다린 시간도 마감에 들어간다
            ServerGate gate = gates.computeIfAbsent(server, s -> new ServerGate(settings.permits()));
            try {
                if (!gate.enter(kind, deadline)) {
                    log.warn("{} 줄에서 마감 (try {})", server, attempt);
                    throw EngineFailure.timeout("생성 서버 줄에서 마감");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw EngineFailure.timeout("기다리는 중 끊김");
            }

            long started = System.nanoTime();
            try {
                // 1회 제한 시간은 줄을 서느라 쓴 시간을 빼고, 실제로 보내는 지금부터 센다
                Duration remaining = remaining(deadline);
                if (remaining.compareTo(MIN_REMAINING) < 0) {
                    throw EngineFailure.timeout("남은 시간이 1초 미만");
                }
                if (isExcluded(server, Instant.now())) {
                    // 줄을 서 있는 사이 앞 요청이 이 서버에 닿지 못해 빠졌다 — 두드리지 않고 다음 서버로
                    lastWasTimeout = false;
                    continue;
                }
                Duration timeout = remaining.compareTo(settings.callTimeout()) < 0 ? remaining : settings.callTimeout();
                HttpRequest req = HttpRequest.newBuilder(URI.create(server + PATH))
                        .timeout(timeout)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                long ms = (System.nanoTime() - started) / 1_000_000;
                int status = res.statusCode();
                if (status == 200) {
                    String text = text(res.body());
                    if (text != null) {
                        log.info("{} -> 200 ({}ms, try {})", server, ms, attempt);
                        return new Generated(text, server, ms, attempt);
                    }
                    log.warn("{} -> 200인데 text가 없거나 JSON이 아님 ({}ms, try {})", server, ms, attempt);
                } else if (status == 422) {
                    log.error("{} -> 422 엔진이 보낸 몸통이 생성 규약과 다름: {} / 보낸 몸통: {}", server, res.body(), body);
                    throw EngineFailure.format("생성 서버가 요청 형식을 거절함 (422)");
                } else {
                    // 503은 살아 있고 바쁠 뿐이라 빼 두지 않는다
                    log.warn("{} -> HTTP {} ({}ms, try {})", server, status, ms, attempt);
                }
                lastWasTimeout = false;
            } catch (HttpConnectTimeoutException | ConnectException e) {
                excludedUntil.put(server, Instant.now().plus(settings.exclude()));
                log.warn("{} 연결 안 됨 -> {}초 빼 둠 (try {})", server, settings.exclude().toSeconds(), attempt);
                lastWasTimeout = false;
            } catch (HttpTimeoutException e) {
                log.warn("{} -> 응답 시간 초과 {}ms (try {})", server, (System.nanoTime() - started) / 1_000_000, attempt);
                if (remaining(deadline).compareTo(MIN_REMAINING) < 0) {
                    throw EngineFailure.timeout("생성 서버 응답 시간 초과");
                }
                lastWasTimeout = true;
            } catch (IOException e) {
                log.warn("{} -> {} (try {})", server, e.toString(), attempt);
                lastWasTimeout = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw EngineFailure.timeout("기다리는 중 끊김");
            } finally {
                gate.leave();
            }
        }
        if (lastWasTimeout) {
            throw EngineFailure.timeout("생성 서버 응답 시간 초과 (" + settings.maxAttempts() + "번)");
        }
        throw EngineFailure.unavailable((int) settings.exclude().toSeconds(),
                "생성 서버 " + settings.maxAttempts() + "번 실패");
    }

    /**
     * 생성 규약의 칸 4개만 (다른 칸을 넣으면 422). 측정용 seed가 켜져 있을 때만 seed 칸을 더한다
     * (생성 서버가 seed 칸을 받는 버전이어야 함).
     */
    private String body(List<Message> messages, Decoding decoding, Integer seed) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messages", messages.stream()
                .map(m -> Map.of("role", m.role(), "content", m.content()))
                .toList());
        body.put("max_tokens", decoding.maxTokens());
        body.put("temperature", decoding.temperature());
        body.put("top_p", decoding.topP());
        if (seed != null) {
            body.put("seed", seed);
        }
        return json.writeValueAsString(body);
    }

    /** 200 몸통의 text. 깨진 JSON이거나 text가 문자열이 아니면 null */
    private String text(String responseBody) {
        try {
            JsonNode text = json.readTree(responseBody).get("text");
            return text != null && text.isString() ? text.asString() : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    /**
     * 라운드로빈. 빠져 있는 서버는 건너뛴다. 모두 빠져 있으면 null.
     * <p>
     * 차례 번호는 한 번만 받고 거기서부터 한 바퀴를 본다 (참고용에서 고친 것 — 서버를 볼 때마다 번호를 새로 받으면
     * 동시에 고르는 요청끼리 번호를 가로채서 살아 있는 서버를 못 보고 끝날 수 있다).
     */
    private String pick() {
        List<String> servers = settings.servers();
        Instant now = Instant.now();
        int start = cursor.getAndIncrement();
        for (int i = 0; i < servers.size(); i++) {
            String s = servers.get(Math.floorMod(start + i, servers.size()));
            if (!isExcluded(s, now)) {
                return s;
            }
        }
        return null;
    }

    private boolean isExcluded(String server, Instant now) {
        Instant until = excludedUntil.get(server);
        return until != null && now.isBefore(until);
    }

    /** 가장 먼저 돌아오는 서버까지 남은 초 (올림, 최소 1) */
    private int secondsUntilFirstReturn() {
        Instant now = Instant.now();
        long millis = settings.servers().stream()
                .map(excludedUntil::get)
                .filter(until -> until != null && until.isAfter(now))
                .mapToLong(until -> Duration.between(now, until).toMillis())
                .min()
                .orElse(0);
        return (int) Math.max(1, (millis + 999) / 1000);
    }

    private static Duration remaining(Instant deadline) {
        return Duration.between(Instant.now(), deadline);
    }
}
