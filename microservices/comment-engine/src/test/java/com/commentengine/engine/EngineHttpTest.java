package com.commentengine.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 엔진을 통째로 띄우고 HTTP로 부른다. 생성 서버는 가짜 2대 (같은 설정으로 움직임).
 * 예문은 틀의 길이 범위(sentence 40~60, summary 70~100, section 15~250)에 맞춘 것이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EngineHttpTest {

    static final StubGenServer GEN_A;
    static final StubGenServer GEN_B;

    static {
        try {
            GEN_A = new StubGenServer();
            GEN_B = new StubGenServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void engine(DynamicPropertyRegistry r) {
        r.add("engine.servers", () -> GEN_A.url() + "," + GEN_B.url());
        r.add("engine.exclude-seconds", () -> "2");
    }

    @AfterAll
    static void stop() {
        GEN_A.close();
        GEN_B.close();
    }

    static final String SENTENCE_A = "평균 점수가 높은 편이며 이번 기록에서도 같은 흐름이 이어지고 있습니다 (+0.12)";
    static final String SENTENCE_B = "응답 속도가 빠른 편이며 이번 기록에서도 같은 흐름이 이어지고 있습니다 (-0.30)";
    static final String SUMMARY = "이번 분석에서 눈에 띄는 점은 평균 점수가 높은 편이라는 것입니다. "
            + "응답 속도도 빠른 편으로 이번 기록에서 같은 흐름이 이어지고 있습니다.";
    static final String SECTION = "평균 점수가 높은 편이고 응답 속도도 빠른 편으로 같은 흐름이 이어집니다 (-0.30)";
    /** 영어가 섞여 CHARSET에 걸리는 문장 */
    static final String ENGLISH = "평균 점수가 높은 편이며 이번 기록에서도 good 흐름이 이어지고 있습니다 (+0.12)";

    static final String ITEM_A = """
            {"key":"avg_score","label":"평균 점수","meaning":"한 번에 얻은 점수의 평균","value_text":"+0.12",
             "direction":"평균 점수가 높은 편입니다","degree":"mid","reliability":"sufficient","rules":[],"must_not":["초보"]}""";
    static final String ITEM_B = """
            {"key":"resp_speed","label":"응답 속도","meaning":"요청에 답하는 빠르기","value_text":"-0.30",
             "direction":"응답 속도가 빠른 편입니다","degree":"mid","reliability":"sufficient","rules":[],"must_not":[]}""";

    @Value("${local.server.port}")
    int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void reset() {
        GEN_A.reset();
        GEN_B.reset();
        answer(defaultAnswer());
    }

    // ---- 가짜 생성 서버 다루기

    private static void answer(Function<String, String> textFor) {
        GEN_A.textFor = textFor;
        GEN_B.textFor = textFor;
    }

    private static void status(int status) {
        GEN_A.status = status;
        GEN_B.status = status;
    }

    private static void delay(Function<String, Integer> delayFor) {
        GEN_A.delayFor = delayFor;
        GEN_B.delayFor = delayFor;
    }

    private static List<String> bodies() {
        return Stream.concat(GEN_A.bodies.stream(), GEN_B.bodies.stream()).toList();
    }

    private static boolean isSummary(String body) {
        return body.contains("요약 코멘트");
    }

    private static boolean isSection(String body) {
        return body.contains("각주");
    }

    /** 요약이면 요약 문장, section이면 section 문장, 아니면 그 항목의 한 문장 (모두 검사를 통과하는 문장) */
    private static Function<String, String> defaultAnswer() {
        return body -> isSummary(body) ? SUMMARY : isSection(body) ? SECTION
                : body.contains("지표: 평균 점수") ? SENTENCE_A : SENTENCE_B;
    }

    // ---- 부르기

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofSeconds(30))
                .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String light(int deadlineMs, String... items) {
        return "{\"context\":{\"name\":\"시험 페이지\",\"rules\":[]},\"items\":[" + String.join(",", items)
                + "],\"deadline_ms\":" + deadlineMs + "}";
    }

    private static String section(String... items) {
        return "{\"context\":{\"name\":\"시험 페이지\"},\"section\":{\"key\":\"basic\",\"title\":\"기본 지표\"},"
                + "\"items\":[" + String.join(",", items) + "],\"deadline_ms\":30000}";
    }

    private JsonNode body(HttpResponse<String> res) {
        return json.readTree(res.body());
    }

    // ---- light

    @Test
    void light_정상() throws Exception {
        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A, ITEM_B));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/items/0/key").asString()).isEqualTo("avg_score");
        assertThat(b.at("/items/0/sentence").asString()).isEqualTo(SENTENCE_A);
        assertThat(b.at("/items/0/attempts").asInt()).isEqualTo(1);
        assertThat(b.at("/items/1/key").asString()).isEqualTo("resp_speed");
        assertThat(b.at("/items/1/sentence").asString()).isEqualTo(SENTENCE_B);
        assertThat(b.get("failed").isArray()).isTrue();
        assertThat(b.get("failed")).isEmpty();
        assertThat(b.at("/summary").asString()).isEqualTo(SUMMARY);
        assertThat(b.get("checks").isObject()).isTrue();
        assertThat(b.get("checks")).isEmpty();
        assertThat(b.at("/versions/engine").asString()).isEqualTo("0.2.0");
        assertThat(b.at("/versions/prompt").asString()).isEqualTo("sentence-v1+summary-v2");
        assertThat(b.at("/versions/model").asString()).isNotBlank();
    }

    @Test
    void light_검사에_떨어지면_다시_만든다() throws Exception {
        AtomicInteger first = new AtomicInteger();
        Function<String, String> normal = defaultAnswer();
        answer(body -> body.contains("지표: 평균 점수") && first.getAndIncrement() == 0 ? ENGLISH : normal.apply(body));

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/items/0/sentence").asString()).isEqualTo(SENTENCE_A);
        assertThat(b.at("/items/0/attempts").asInt()).isEqualTo(2);
        assertThat(b.at("/checks/CHARSET").asInt()).isEqualTo(1);
        assertThat(b.get("checks").size()).isEqualTo(1);
    }

    @Test
    void light_끝내_못_넘으면_failed에_넣고_200() throws Exception {
        Function<String, String> normal = defaultAnswer();
        answer(body -> body.contains("지표: 평균 점수") ? ENGLISH : normal.apply(body));

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A, ITEM_B));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/failed/0").asString()).isEqualTo("avg_score");
        assertThat(b.get("failed")).hasSize(1);
        assertThat(b.get("items")).hasSize(1);
        assertThat(b.at("/items/0/key").asString()).isEqualTo("resp_speed");
        assertThat(b.at("/checks/CHARSET").asInt()).isEqualTo(3);
        assertThat(bodies().stream().filter(x -> x.contains("지표: 평균 점수"))).as("그 항목으로 받은 횟수").hasSize(3);
    }

    @Test
    void light_요약만_못_넘으면_summary가_null() throws Exception {
        Function<String, String> normal = defaultAnswer();
        answer(body -> isSummary(body) ? "요약 good" : normal.apply(body));

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A, ITEM_B));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.has("summary")).isTrue();
        assertThat(b.get("summary").isNull()).isTrue();
        assertThat(b.get("items")).hasSize(2);
        assertThat(b.get("failed")).isEmpty();
    }

    @Test
    void light_항목은_끝난_순서가_아니라_요청_순서() throws Exception {
        delay(body -> body.contains("지표: 평균 점수") ? 500 : 0);

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A, ITEM_B));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/items/0/key").asString()).isEqualTo("avg_score");
        assertThat(b.at("/items/1/key").asString()).isEqualTo("resp_speed");
    }

    @Test
    void 선택_칸을_모두_뺀_최소_요청도_200() throws Exception {
        String minimal = """
                {"key":"avg_score","label":"평균 점수","meaning":"한 번에 얻은 점수의 평균","value_text":"+0.12",
                 "direction":"평균 점수가 높은 편입니다","degree":"mid","reliability":"sufficient"}""";
        // 항목이 하나뿐이라 section 문장도 그 항목 값만 인용해야 한다 (다른 값이면 NUMBER에 걸림)
        Function<String, String> normal = defaultAnswer();
        answer(body -> isSection(body) ? "평균 점수가 높은 편이고 이번 기록에서도 같은 흐름이 이어집니다 (+0.12)" : normal.apply(body));

        HttpResponse<String> light = post("/v1/comments/light", "{\"items\":[" + minimal + "],\"deadline_ms\":30000}");
        HttpResponse<String> section = post("/v1/comments/section",
                "{\"section\":{\"key\":\"basic\",\"title\":\"기본 지표\"},\"items\":[" + minimal + "],\"deadline_ms\":30000}");

        assertThat(light.statusCode()).as(light.body()).isEqualTo(200);
        assertThat(body(light).at("/items/0/sentence").asString()).isEqualTo(SENTENCE_A);
        assertThat(section.statusCode()).as(section.body()).isEqualTo(200);
        assertThat(body(section).at("/status").asString()).isEqualTo("ok");
        // context가 없으면 틀의 기본 이름이 들어간다
        assertThat(GEN_A.bodies.stream().anyMatch(b -> b.contains("이 페이지")) || GEN_B.bodies.stream().anyMatch(b -> b.contains("이 페이지")))
                .isTrue();
    }

    @Test
    void 항목_32개도_요청_순서대로_모두_답한다() throws Exception {
        List<String> items = new java.util.ArrayList<>();
        for (int i = 0; i < 32; i++) {
            items.add(ITEM_A.replace("avg_score", "k" + i));
        }

        HttpResponse<String> res = post("/v1/comments/light", light(30000, items.toArray(String[]::new)));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.get("items")).hasSize(32);
        for (int i = 0; i < 32; i++) {
            assertThat(b.at("/items/" + i + "/key").asString()).isEqualTo("k" + i);
        }
        assertThat(GEN_A.maxInFlight.get()).as("서버당 한 번에 하나").isEqualTo(1);
        assertThat(GEN_B.maxInFlight.get()).isEqualTo(1);
    }

    // ---- 생성 장애

    @Test
    void 생성_서버가_바쁘면_503과_Retry_After_헤더() throws Exception {
        status(503);

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(503);
        assertThat(body(res).at("/error_code").asString()).isEqualTo("LLM_UNAVAILABLE");
        assertThat(res.headers().firstValue("Retry-After")).hasValue("2");
    }

    @Test
    void 마감이_지나면_504로_마감_안에_답한다() throws Exception {
        delay(body -> 3000);

        long t0 = System.nanoTime();
        HttpResponse<String> res = post("/v1/comments/light", light(1500, ITEM_A));
        Duration took = Duration.ofNanos(System.nanoTime() - t0);

        assertThat(res.statusCode()).as(res.body()).isEqualTo(504);
        assertThat(body(res).at("/error_code").asString()).isEqualTo("LLM_TIMEOUT");
        assertThat(res.headers().firstValue("Retry-After")).isEmpty();
        // 엔진 마감은 1.2초(1500 − 300). 가짜 서버(3초)를 기다리지 않았는지만 본다 — CI가 느려도 흔들리지 않게 여유를 둠
        assertThat(took).isLessThan(Duration.ofMillis(2000));
    }

    @Test
    void 형식_거절_422면_502이고_같은_요청을_다시_보내지_않는다() throws Exception {
        status(422);

        HttpResponse<String> res = post("/v1/comments/light", light(30000, ITEM_A));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(502);
        assertThat(body(res).at("/error_code").asString()).isEqualTo("LLM_FORMAT");
        List<String> sent = bodies();
        assertThat(new HashSet<>(sent)).as("같은 몸통을 두 번 보내지 않음").hasSize(sent.size());
    }

    // ---- 잘못된 요청

    @Test
    void 잘못된_요청은_모두_400_INVALID_PAYLOAD() throws Exception {
        List<String> bad = List.of(
                light(30000),                                   // items 빈 목록
                light(500, ITEM_A),                             // deadline_ms 범위 밖
                light(30000, ITEM_A, ITEM_A),                   // key 중복
                "{\"items\":[" + ITEM_A + "],\"deadline_ms\":",  // 깨진 JSON
                light(30000, ITEM_A.replace("\"mid\"", "\"huge\"")), // 모르는 degree
                light(30000, ITEM_A.replace("\"label\":\"평균 점수\",", ""))); // 필수 칸 없음
        for (String req : bad) {
            HttpResponse<String> res = post("/v1/comments/light", req);
            assertThat(res.statusCode()).as(req + " → " + res.body()).isEqualTo(400);
            JsonNode b = body(res);
            assertThat(b.at("/error_code").asString()).isEqualTo("INVALID_PAYLOAD");
            assertThat(b.at("/message").asString()).as("요청 값을 찍지 않음").doesNotContain("avg_score", "평균 점수", "huge");
        }
        assertThat(GEN_A.received.get() + GEN_B.received.get()).as("생성 서버를 부르지 않음").isZero();
    }

    @Test
    void 스프링이_정한_오류도_같은_몸통으로_상태는_그대로() throws Exception {
        HttpResponse<String> noType = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/comments/light"))
                .POST(HttpRequest.BodyPublishers.ofString(light(30000, ITEM_A))).build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> wrongMethod = get("/v1/comments/light");
        HttpResponse<String> noPath = get("/v1/nope");

        assertThat(noType.statusCode()).as(noType.body()).isEqualTo(415);
        assertThat(wrongMethod.statusCode()).as(wrongMethod.body()).isEqualTo(405);
        assertThat(noPath.statusCode()).as(noPath.body()).isEqualTo(404);
        for (HttpResponse<String> res : List.of(noType, wrongMethod, noPath)) {
            assertThat(body(res).at("/error_code").asString()).isEqualTo("INVALID_PAYLOAD");
        }
        assertThat(GEN_A.received.get() + GEN_B.received.get()).isZero();
    }

    @Test
    void 잘못된_칸은_계약_이름으로_알려_준다() throws Exception {
        HttpResponse<String> res = post("/v1/comments/light", light(500, ITEM_A));

        assertThat(body(res).at("/message").asString()).contains("deadline_ms");
    }

    // ---- section

    @Test
    void section_정상이면_ok() throws Exception {
        HttpResponse<String> res = post("/v1/comments/section", section(ITEM_A, ITEM_B));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/status").asString()).isEqualTo("ok");
        assertThat(b.at("/text").asString()).isEqualTo(SECTION);
        assertThat(b.at("/attempts").asInt()).isEqualTo(1);
        assertThat(b.at("/versions/prompt").asString()).isEqualTo("section-v2");
    }

    @Test
    void section_끝내_못_넘으면_failed이고_200() throws Exception {
        answer(body -> ENGLISH);

        HttpResponse<String> res = post("/v1/comments/section", section(ITEM_A));

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/status").asString()).isEqualTo("failed");
        assertThat(b.at("/text").asString()).isEmpty();
        assertThat(b.at("/attempts").asInt()).isEqualTo(3);
        assertThat(b.at("/checks/CHARSET").asInt()).isEqualTo(3);
    }

    // ---- 정보 · 헬스

    @Test
    void info() throws Exception {
        HttpResponse<String> res = get("/v1/info");

        assertThat(res.statusCode()).isEqualTo(200);
        JsonNode b = body(res);
        assertThat(b.at("/engine").asString()).isEqualTo("0.2.0");
        assertThat(b.at("/prompt").asString()).isEqualTo("sentence-v1+summary-v2+section-v2");
        assertThat(b.at("/model").asString()).isNotBlank();
    }

    @Test
    void actuator_health는_UP() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
        assertThat(body(res).at("/status").asString()).isEqualTo("UP");
    }
}
