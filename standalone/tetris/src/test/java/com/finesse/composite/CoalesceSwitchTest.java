package com.finesse.composite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.commentengine.api.ItemSentence;
import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 합치기 스위치 light.cache.coalesce (#38, finesse-api 코드 그대로) — 엔진(EngineClient)을 가짜로 두고 남길 수 있는 응답을 줘서
 * true면 두 번째가 캐시, false면 요청마다 엔진에 가는지 본다.
 */
class CoalesceSwitchTest {

    static final HttpServer ANALYTICS = FakeServers.analytics();

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("analytics.base-url", () -> "http://127.0.0.1:" + ANALYTICS.getAddress().getPort());
    }

    @AfterAll
    static void stopAll() {
        ANALYTICS.stop(0);
    }

    static LightResponse full(LightRequest req) {
        List<ItemSentence> items = req.items().stream().map(i -> new ItemSentence(i.key(), "엔진 문장.", 1)).toList();
        return new LightResponse("엔진 요약.", items, List.of(), Map.of(), null);
    }

    abstract static class Base {
        @MockitoBean
        EngineClient engine;

        @Autowired
        LightCommentService light;

        @Value("${local.server.port}")
        int port;

        final HttpClient client = HttpClient.newHttpClient();

        @BeforeEach
        void reset0() {
            reset(engine);
            when(engine.light(any())).thenAnswer(a -> full(a.getArgument(0)));
            light.clearCache();
        }

        int get() throws Exception {
            return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                    + "/api/v1/comment/abc?scope=light")).build(), HttpResponse.BodyHandlers.ofString()).statusCode();
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class 기본값 extends Base {
        @Test
        void 두_번째는_캐시라_엔진을_한_번만_부른다() throws Exception {
            assertThat(get()).isEqualTo(200);
            assertThat(get()).isEqualTo(200);
            verify(engine, times(1)).light(any());
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "light.cache.coalesce=false")
    class 끔 extends Base {
        @Test
        void 요청마다_엔진을_부른다() throws Exception {
            assertThat(get()).isEqualTo(200);
            assertThat(get()).isEqualTo(200);
            verify(engine, times(2)).light(any());
        }
    }
}
