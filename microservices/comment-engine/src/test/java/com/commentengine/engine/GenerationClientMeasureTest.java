package com.commentengine.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 측정용 seed · 프롬프트 로그 (engine.measure.*) — 꺼 두면 지금과 같고, 켜면 같은 입력에 같은 seed */
class GenerationClientMeasureTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<Message> MESSAGES = List.of(Message.system("규칙"), Message.user("평균 점수"));
    private static final List<Message> OTHER = List.of(Message.system("규칙"), Message.user("다른 지표"));
    private static final Decoding DECODING = new Decoding(0.4, 0.9, 119);

    private final StubGenServer stub;

    GenerationClientMeasureTest() throws IOException {
        stub = new StubGenServer();
    }

    @AfterEach
    void tearDown() {
        stub.close();
    }

    private GenerationClient client(MeasureSettings measure) {
        return new GenerationClient(new GenerationSettings(List.of(stub.url()), Duration.ofMillis(500),
                Duration.ofSeconds(10), Duration.ofSeconds(30), 3, 1), measure);
    }

    private static Instant deadline() {
        return Instant.now().plus(Duration.ofSeconds(10));
    }

    private JsonNode send(GenerationClient client, List<Message> messages, int write) {
        client.generate(GenerationKind.LIGHT, messages, DECODING, deadline(), write);
        return JSON.readTree(stub.lastBody);
    }

    @Test
    void 꺼_두면_몸통은_지금처럼_칸_4개() {
        JsonNode body = send(client(MeasureSettings.OFF), MESSAGES, 1);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("messages", "max_tokens", "temperature", "top_p");

        // 다시 만들 때(write 2)도 seed 칸은 없다
        body = send(client(MeasureSettings.OFF), MESSAGES, 2);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("messages", "max_tokens", "temperature", "top_p");
    }

    @Test
    void 로그만_켜도_몸통은_그대로() {
        JsonNode body = send(client(new MeasureSettings(null, true)), MESSAGES, 1);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("messages", "max_tokens", "temperature", "top_p");
    }

    @Test
    void 기존_생성_메서드는_첫_번째로_만든_것과_같다() {
        GenerationClient client = client(new MeasureSettings(42L, false));
        client.generate(GenerationKind.LIGHT, MESSAGES, DECODING, deadline());
        int viaOld = JSON.readTree(stub.lastBody).get("seed").asInt();
        int viaFirst = send(client, MESSAGES, 1).get("seed").asInt();
        assertThat(viaOld).isEqualTo(viaFirst);
    }

    @Test
    void 켜면_seed_칸이_붙고_나머지_칸은_같다() {
        JsonNode off = send(client(MeasureSettings.OFF), MESSAGES, 1);
        JsonNode on = send(client(new MeasureSettings(42L, false)), MESSAGES, 1);

        assertThat(on.propertyNames())
                .containsExactlyInAnyOrder("messages", "max_tokens", "temperature", "top_p", "seed");
        assertThat(on.get("seed").isInt()).isTrue();
        assertThat(on.get("seed").asInt()).isBetween(0, Integer.MAX_VALUE);
        for (String key : List.of("messages", "max_tokens", "temperature", "top_p")) {
            assertThat(on.get(key)).as(key).isEqualTo(off.get(key));
        }
    }

    @Test
    void 같은_입력이면_클라이언트가_달라도_같은_seed() {
        // MSA 엔진과 독립 앱 안의 엔진 복사본처럼, 따로 뜬 두 클라이언트가 같은 프롬프트에 같은 seed를 보내야 한다
        int a = send(client(new MeasureSettings(42L, false)), MESSAGES, 1).get("seed").asInt();
        GenerationClient other = client(new MeasureSettings(42L, false));
        send(other, OTHER, 1);  // 앞에 다른 요청이 있어도 (요청 순서와 상관없음)
        int b = send(other, MESSAGES, 1).get("seed").asInt();
        assertThat(b).isEqualTo(a);
    }

    @Test
    void 다시_만들_때_프롬프트가_다를_때_기준_seed가_다를_때는_seed가_바뀐다() {
        GenerationClient client = client(new MeasureSettings(42L, false));
        int first = send(client, MESSAGES, 1).get("seed").asInt();
        int second = send(client, MESSAGES, 2).get("seed").asInt();
        int third = send(client, MESSAGES, 3).get("seed").asInt();
        int otherPrompt = send(client, OTHER, 1).get("seed").asInt();
        int otherBase = send(client(new MeasureSettings(43L, false)), MESSAGES, 1).get("seed").asInt();

        assertThat(List.of(first, second, third, otherPrompt, otherBase)).doesNotHaveDuplicates();
    }

    @Test
    void seed_설정_글자() {
        assertThat(MeasureSettings.parseSeed(null)).isNull();
        assertThat(MeasureSettings.parseSeed("")).isNull();
        assertThat(MeasureSettings.parseSeed("  ")).isNull();
        assertThat(MeasureSettings.parseSeed(" 20261229 ")).isEqualTo(20261229L);
        assertThat(MeasureSettings.parseSeed("-1")).isEqualTo(-1L);  // 기준 seed는 아무 정수나 됨 — 보내는 값은 늘 0 이상
        assertThatThrownBy(() -> MeasureSettings.parseSeed("abc")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MeasureSettings.parseSeed("1.5")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 보내는_seed는_생성_서버가_받는_범위() {
        MeasureSettings measure = new MeasureSettings(-7L, false);
        for (int write = 1; write <= 3; write++) {
            for (int i = 0; i < 200; i++) {
                assertThat(measure.seedFor("프롬프트 " + i, write)).isBetween(0, Integer.MAX_VALUE);
            }
        }
        assertThatThrownBy(() -> MeasureSettings.OFF.seedFor("프롬프트", 1)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 해시는_같은_글자면_같다() {
        assertThat(MeasureSettings.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(MeasureSettings.sha256Hex("평균 점수")).hasSize(64).isEqualTo(MeasureSettings.sha256Hex("평균 점수"));
    }
}
