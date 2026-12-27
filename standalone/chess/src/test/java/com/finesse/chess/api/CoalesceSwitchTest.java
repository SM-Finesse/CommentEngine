package com.finesse.chess.api;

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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 합치기 스위치 light.cache.coalesce — 엔진(EngineClient)을 가짜로 두고 "남길 수 있는" 응답(대체 문장 없음)을 돌려줘서,
 * true면 두 번째 요청이 캐시에서, false면 요청마다 엔진에 가는지 본다 (칩의 CoalesceOffTest와 같은 확인).
 */
class CoalesceSwitchTest {

    static final HttpServer LICHESS = Fakes.lichess();

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("lichess.base-url", () -> "http://127.0.0.1:" + LICHESS.getAddress().getPort());
    }

    @AfterAll
    static void stopAll() {
        LICHESS.stop(0);
    }

    static LightResponse full(LightRequest req) {
        List<ItemSentence> items = req.items().stream().map(i -> new ItemSentence(i.key(), "엔진 문장.", 1)).toList();
        return new LightResponse("엔진 요약.", items, List.of(), Map.of(), null);
    }

    abstract static class Base {
        @MockitoBean
        EngineClient engine;

        @Autowired
        CommentService comments;

        @Autowired
        StatsService stats;

        @BeforeEach
        void reset0() {
            reset(engine);
            when(engine.light(any())).thenAnswer(a -> full(a.getArgument(0)));
            comments.clearCache();
            stats.clear();
        }
    }

    @Nested
    @SpringBootTest(properties = "lichess.backoff=10ms")
    class 기본값 extends Base {
        @Test
        void 두_번째는_캐시라_엔진을_한_번만_부른다() {
            comments.light("player_a", null);
            comments.light("player_a", null);
            verify(engine, times(1)).light(any());
        }
    }

    @Nested
    @SpringBootTest(properties = {"lichess.backoff=10ms", "light.cache.coalesce=false"})
    class 끔 extends Base {
        @Test
        void 요청마다_엔진을_부른다() {
            comments.light("player_a", null);
            comments.light("player_a", null);
            verify(engine, times(2)).light(any());
        }
    }
}
