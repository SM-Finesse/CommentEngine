package com.finesse.composite.heavy;

import static org.assertj.core.api.Assertions.assertThat;

import com.commentengine.api.SectionRequest;
import com.finesse.composite.heavy.HeavyEvents.ChapterResult;
import com.finesse.composite.heavy.HeavyEvents.Done;
import com.finesse.composite.heavy.HeavyEvents.StreamError;
import com.finesse.tetris.api.StatsResponse;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 조각 9 1일차 시험 10개 (지침 2.5) — 가짜 {@link SectionCaller}(람다)와 목록에 쌓는 {@link HeavyEvents}. 스프링 없이.
 */
class HeavyStreamTest {

    static final HeavyChapterBook BOOK = HeavyChapterBook.load(Path.of("../config/heavy-chapters.json"));
    static final List<String> ENGINE_CHAPTERS = HeavyChapters.CHAPTER_ORDER.stream().filter(c -> !c.equals("rivals")).toList();

    final ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor();
    final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    final Cache<String, Map<String, ChapterResult>> cache = Caffeine.newBuilder().build();

    @AfterEach
    void stop() {
        callers.shutdownNow();
        scheduler.shutdownNow();
    }

    HeavyStream stream(Duration deadline, int parallel, Duration ping) {
        return new HeavyStream(new HeavyChapters(BOOK, new Random(7)), cache,
                new HeavyStream.Settings(deadline, parallel, ping), callers, scheduler);
    }

    HeavyStream stream() {
        return stream(Duration.ofSeconds(5), 2, Duration.ofSeconds(10));
    }

    /** 시작하고 끝날 때까지 기다린다 */
    static ListEvents run(HeavyStream s, StatsResponse stats, SectionCaller caller) throws Exception {
        return run(s, stats, caller, new ListEvents(Integer.MAX_VALUE));
    }

    static ListEvents run(HeavyStream s, StatsResponse stats, SectionCaller caller, ListEvents events) throws Exception {
        HeavyStream.start(events);
        s.run(stats, System.nanoTime(), events, caller).get(10, TimeUnit.SECONDS);
        return events;
    }

    // ---- 1 ----

    @Test
    void 정상이면_start_챕터_8개_done_complete_순서() throws Exception {
        FakeCaller caller = new FakeCaller(key -> SectionOutcome.ok("각주 " + key + ".", 1));

        ListEvents ev = run(stream(), stats("u1", "2026-11-30T09:00:00Z", true), caller);

        assertThat(ev.names.get(0)).isEqualTo("start:8");
        assertThat(ev.chapterIds()).containsExactlyInAnyOrderElementsOf(HeavyChapters.CHAPTER_ORDER).doesNotHaveDuplicates();
        assertThat(ev.names.get(ev.names.size() - 2)).isEqualTo("done");
        assertThat(ev.names.get(ev.names.size() - 1)).isEqualTo("complete");
        assertThat(ev.done.completed()).isEqualTo(8);
        assertThat(ev.done.failedChapters()).isEmpty();
        assertThat(ev.chapter("attack")).isEqualTo(new ChapterResult("attack", "ok", "각주 attack.", 1));
        assertThat(caller.keys).containsExactlyInAnyOrderElementsOf(ENGINE_CHAPTERS);
        assertThat(caller.deadlines).allSatisfy(d -> assertThat(d).isBetween(1000, 5000)); // 남은 시간으로
    }

    // ---- 2 ----

    @Test
    void 챕터는_끝나는_대로_보낸다() throws Exception {
        FakeCaller caller = new FakeCaller(key -> {
            sleep(switch (key) {
                case "attack" -> 300;
                case "tr_trend" -> 10;
                default -> 100;
            });
            return SectionOutcome.ok("각주.", 0);
        });

        ListEvents ev = run(stream(Duration.ofSeconds(5), 8, Duration.ofSeconds(10)), stats("u2", "t", true), caller);

        List<String> order = ev.chapterIds();
        assertThat(order.get(0)).as("rivals는 엔진을 부르지 않아 바로").isEqualTo("rivals");
        assertThat(order.indexOf("tr_trend")).isLessThan(order.indexOf("playstyle"));
        assertThat(order.get(order.size() - 1)).as("가장 늦은 attack이 마지막").isEqualTo("attack");
    }

    // ---- 3 ----

    @Test
    void 마감이_되면_안_온_챕터는_timeout이고_늦게_와도_두_번_나가지_않는다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch lateArrived = new CountDownLatch(1);
        FakeCaller caller = new FakeCaller(key -> {
            if (key.equals("defense")) {
                await(release);
                lateArrived.countDown();
                return SectionOutcome.ok("늦은 각주.", 0);
            }
            return SectionOutcome.ok("각주.", 0);
        });
        // 마감 2초 — 1초로 두면 부를 때 남은 시간이 1000ms 미만이라 계약 규칙대로 전부 부르지 않고 timeout이 된다
        HeavyStream s = stream(Duration.ofSeconds(2), 8, Duration.ofSeconds(10));

        long t0 = System.nanoTime();
        ListEvents ev = run(s, stats("u3", "t", true), caller);
        long ms = (System.nanoTime() - t0) / 1_000_000;

        assertThat(ms).as("마감 2초에 끝남 (기다리지 않고 깨어남)").isBetween(1900L, 4000L);
        assertThat(ev.chapter("defense").status()).isEqualTo("timeout");
        assertThat(ev.chapter("defense").attemptCount()).as("timeout은 attempt_count 칸 없음").isNull();
        assertThat(ev.done.failedChapters()).containsExactly("defense");
        assertThat(ev.done.completed()).isEqualTo(7);

        release.countDown();
        assertThat(lateArrived.await(3, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(100);
        assertThat(ev.chapterIds().stream().filter("defense"::equals)).as("defense는 한 번만").hasSize(1);
        assertThat(ev.names.get(ev.names.size() - 1)).as("complete 뒤로 아무것도 안 나감").isEqualTo("complete");
    }

    // ---- 4 ----

    @Test
    void 콜드스타트는_8개_failed이고_엔진을_부르지_않는다() throws Exception {
        FakeCaller caller = new FakeCaller(key -> SectionOutcome.ok("x", 0));
        StatsResponse cold = JSON.readValue("""
                {"username":"cold","cold_start":true,"match_count":3,"updated_at":"2026-11-30T09:00:00Z"}""",
                StatsResponse.class);

        ListEvents ev = run(stream(), cold, caller);

        assertThat(ev.chapterIds()).containsExactlyElementsOf(HeavyChapters.CHAPTER_ORDER);
        assertThat(ev.chapters).allSatisfy(c -> {
            assertThat(c.status()).isEqualTo("failed");
            assertThat(c.footnote()).isNull();
            assertThat(c.attemptCount()).isZero();
        });
        assertThat(ev.done.completed()).isZero();
        assertThat(ev.done.failedChapters()).hasSize(8);
        assertThat(caller.calls.get()).isZero();
        assertThat(ev.names.get(ev.names.size() - 1)).isEqualTo("complete");
    }

    // ---- 5 ----

    @Test
    void rivals와_값이_없는_챕터는_엔진에_가지_않고_ok() throws Exception {
        FakeCaller caller = new FakeCaller(key -> SectionOutcome.ok("각주.", 0));

        ListEvents ev = run(stream(), stats("u5", "t", false), caller); // playstyle 값 없음

        assertThat(caller.keys).doesNotContain("rivals", "playstyle").hasSize(6);
        assertThat(ev.chapter("rivals")).isEqualTo(new ChapterResult("rivals", "ok", RivalsFootnote.of(rivals()), 0));
        assertThat(ev.chapter("playstyle")).isEqualTo(new ChapterResult("playstyle", "ok", HeavyChapters.NO_DATA, 0));
        assertThat(ev.done.completed()).isEqualTo(8);
        // NO_DATA는 캐시에 남지 않고, rivals는 남는다
        Map<String, ChapterResult> cached = cache.getIfPresent(HeavyStream.cacheKey(stats("u5", "t", false)));
        assertThat(cached).containsKey("rivals").doesNotContainKey("playstyle");
    }

    // ---- 6 ----

    @Test
    void failed는_footnote_칸이_없고_timeout은_timeout() throws Exception {
        FakeCaller caller = new FakeCaller(key -> switch (key) {
            case "attack" -> SectionOutcome.failed(2);
            case "defense" -> SectionOutcome.timeout();
            default -> SectionOutcome.ok("각주.", 0);
        });

        ListEvents ev = run(stream(), stats("u6", "t", true), caller);

        assertThat(ev.chapter("attack")).isEqualTo(new ChapterResult("attack", "failed", null, 2));
        assertThat(ev.chapter("defense")).isEqualTo(new ChapterResult("defense", "timeout", null, null));
        assertThat(ev.done.failedChapters()).containsExactlyInAnyOrder("attack", "defense");
        String json = JSON_SNAKE.writeValueAsString(ev.chapter("attack"));
        assertThat(json).isEqualTo("{\"chapter_id\":\"attack\",\"status\":\"failed\",\"attempt_count\":2}");
    }

    // ---- 7 ----

    @Test
    void 캐시는_ok만_남기고_두_번째는_failed였던_챕터만_다시_updated_at이_바뀌면_전부_다시() throws Exception {
        HeavyStream s = stream();
        FakeCaller first = new FakeCaller(key -> key.equals("attack") ? SectionOutcome.failed(1) : SectionOutcome.ok("각주.", 0));
        run(s, stats("u7", "2026-11-30T09:00:00Z", true), first);
        assertThat(first.keys).hasSize(7);

        FakeCaller second = new FakeCaller(key -> SectionOutcome.ok("각주.", 0));
        ListEvents ev2 = run(s, stats("u7", "2026-11-30T09:00:00Z", true), second);
        assertThat(second.keys).as("ok였던 챕터는 다시 안 부름").containsExactly("attack");
        assertThat(ev2.done.completed()).isEqualTo(8);

        FakeCaller third = new FakeCaller(key -> SectionOutcome.ok("각주.", 0));
        ListEvents ev3 = run(s, stats("u7", "2026-11-30T09:30:00Z", true), third);
        assertThat(third.keys).as("통계가 새로 계산되면 전부 다시").hasSize(7);
        assertThat(ev3.done.completed()).isEqualTo(8);

        FakeCaller fourth = new FakeCaller(key -> SectionOutcome.ok("각주.", 0));
        ListEvents ev4 = run(s, stats("u7", "2026-11-30T09:30:00Z", true), fourth);
        assertThat(fourth.calls.get()).as("8개 모두 캐시에 있으면 엔진 0번").isZero();
        assertThat(ev4.chapterIds()).containsExactlyElementsOf(HeavyChapters.CHAPTER_ORDER);
        assertThat(ev4.done.completed()).isEqualTo(8);
    }

    // ---- 8 ----

    @Test
    void ping_간격마다_ping이_나간다() throws Exception {
        FakeCaller caller = new FakeCaller(key -> {
            sleep(450);
            return SectionOutcome.ok("각주.", 0);
        });

        ListEvents ev = run(stream(Duration.ofSeconds(5), 8, Duration.ofMillis(100)), stats("u8", "t", true), caller);

        int doneAt = ev.names.indexOf("done");
        long pings = ev.names.subList(0, doneAt).stream().filter("ping"::equals).count();
        assertThat(pings).isGreaterThanOrEqualTo(2);
        assertThat(ev.names.subList(doneAt, ev.names.size())).as("done 뒤로 ping 없음").doesNotContain("ping");
    }

    // ---- 9 ----

    @Test
    void 화면이_닫히면_더_보내지_않지만_엔진_호출은_끝까지_하고_캐시에_넣는다() throws Exception {
        FakeCaller caller = new FakeCaller(key -> SectionOutcome.ok("각주.", 0));
        ListEvents ev = new ListEvents(2); // 2번째 chapter부터 false

        run(stream(), stats("u9", "t", true), caller, ev);

        assertThat(ev.chapters).hasSize(1);
        assertThat(ev.names).doesNotContain("done");
        assertThat(ev.names.get(ev.names.size() - 1)).isEqualTo("complete");
        assertThat(caller.calls.get()).as("엔진 호출은 끝까지").isEqualTo(7);
        Map<String, ChapterResult> cached = cache.getIfPresent(HeavyStream.cacheKey(stats("u9", "t", true)));
        assertThat(cached).as("캐시에는 들어감").hasSize(8);
    }

    // ---- 10 ----

    @Test
    void 한_번에_부르는_section은_parallel_sections개를_넘지_않는다() throws Exception {
        AtomicInteger now = new AtomicInteger();
        AtomicInteger max = new AtomicInteger();
        FakeCaller caller = new FakeCaller(key -> {
            max.accumulateAndGet(now.incrementAndGet(), Math::max);
            sleep(100);
            now.decrementAndGet();
            return SectionOutcome.ok("각주.", 0);
        });

        run(stream(Duration.ofSeconds(5), 2, Duration.ofSeconds(10)), stats("u10", "t", true), caller);

        assertThat(max.get()).isEqualTo(2);
        assertThat(caller.calls.get()).isEqualTo(7);
    }

    // ---- 시험 도구 ----

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final JsonMapper JSON_SNAKE = JsonMapper.builder()
            .propertyNamingStrategy(tools.jackson.databind.PropertyNamingStrategies.SNAKE_CASE).build();

    /** 받은 이벤트를 쌓는다. closeAt번째 chapter부터 false(화면이 닫힘) */
    static final class ListEvents implements HeavyEvents {
        final List<String> names = new CopyOnWriteArrayList<>();
        final List<ChapterResult> chapters = new CopyOnWriteArrayList<>();
        volatile Done done;
        private final int closeAt;
        private volatile boolean closed;

        ListEvents(int closeAt) {
            this.closeAt = closeAt;
        }

        @Override
        public boolean start(int totalChapters) {
            names.add("start:" + totalChapters);
            return true;
        }

        @Override
        public boolean chapter(ChapterResult chapter) {
            if (closed || chapters.size() + 1 >= closeAt) {
                closed = true;
                return false;
            }
            chapters.add(chapter);
            names.add("chapter:" + chapter.chapterId());
            return true;
        }

        @Override
        public boolean ping() {
            if (closed) {
                return false;
            }
            names.add("ping");
            return true;
        }

        @Override
        public boolean done(Done d) {
            if (closed) {
                return false;
            }
            done = d;
            names.add("done");
            return true;
        }

        @Override
        public boolean error(StreamError error) {
            names.add("error");
            return true;
        }

        @Override
        public void complete() {
            names.add("complete");
        }

        List<String> chapterIds() {
            return chapters.stream().map(ChapterResult::chapterId).toList();
        }

        ChapterResult chapter(String id) {
            return chapters.stream().filter(c -> c.chapterId().equals(id)).findFirst().orElseThrow();
        }
    }

    /** 챕터 key → 결과. 받은 key·deadline_ms와 호출 수를 기억 */
    static final class FakeCaller implements SectionCaller {
        final List<String> keys = Collections.synchronizedList(new ArrayList<>());
        final List<Integer> deadlines = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger calls = new AtomicInteger();
        private final Function<String, SectionOutcome> answer;

        FakeCaller(Function<String, SectionOutcome> answer) {
            this.answer = answer;
        }

        @Override
        public SectionOutcome call(SectionRequest request) {
            calls.incrementAndGet();
            keys.add(request.section().key());
            deadlines.add(request.deadlineMs());
            return answer.apply(request.section().key());
        }
    }

    static StatsResponse.Rivals rivals() {
        return JSON.readValue("""
                {"items":[{"nickname_masked":"r***","matches":6,"wins":5,"losses":1}],"page":1,"page_size":20,"total":1}""",
                StatsResponse.Rivals.class);
    }

    /** 7챕터 모두 값이 있는 통계. withPlaystyle=false면 플레이스타일 값이 없어 그 챕터는 NO_DATA */
    static StatsResponse stats(String user, String updatedAt, boolean withPlaystyle) {
        String playstyle = withPlaystyle
                ? "\"playstyle_relative\":{\"delta_opener\":0.1,\"delta_plonk\":-0.2,\"delta_stride\":0.05,\"delta_inf_ds\":-0.1},"
                : "";
        String updated = updatedAt.equals("t") ? "2026-11-30T09:00:00Z" : updatedAt;
        return JSON.readValue("""
                {"username":"%s","cold_start":false,"match_count":40,"updated_at":"%s",
                 "rivals":{"items":[{"nickname_masked":"r***","matches":6,"wins":5,"losses":1}],"page":1,"page_size":20,"total":1},
                 "delta_metrics":{"tr_trend_delta":12.5,%s
                   "attack":{"delta_app":0.12,"delta_weighted_app":0.05},
                   "defense":{"delta_vs_apm":-0.07,"delta_cheese_index":-14.5},
                   "strength_split":-0.2,"comeback_rate":0.31,"comeback_rate_against":0.29,
                   "session_vs_slope":4.6}}
                """.formatted(user, updated, playstyle), StatsResponse.class);
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
