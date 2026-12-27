package com.finesse.composite.heavy;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * {@link HeavyEvents}의 진짜 구현 — {@link SseEmitter}로 보낸다.
 * 보내다 IOException(화면이 닫힘)이나 IllegalStateException(이미 끝난 emitter)이 나면 그 뒤로는 보내지 않는다.
 * emitter가 시간 초과·오류로 끝나도 같은 표시를 한다.
 */
public class SseHeavyEvents implements HeavyEvents {

    private final SseEmitter emitter;
    private final AtomicBoolean closed = new AtomicBoolean();

    public SseHeavyEvents(SseEmitter emitter) {
        this.emitter = emitter;
        emitter.onError(e -> closed.set(true));
        emitter.onTimeout(() -> closed.set(true));
        emitter.onCompletion(() -> closed.set(true));
    }

    @Override
    public boolean start(int totalChapters) {
        return send(SseEmitter.event().name("start").data(new Start(totalChapters)));
    }

    @Override
    public boolean chapter(ChapterResult chapter) {
        return send(SseEmitter.event().id(chapter.chapterId()).name("chapter").data(chapter));
    }

    /** 이벤트가 아니라 주석 줄 ": ping" — 프록시·브라우저가 오래 조용한 스트림을 끊지 않게 */
    @Override
    public boolean ping() {
        return send(SseEmitter.event().comment("ping"));
    }

    @Override
    public boolean done(Done done) {
        return send(SseEmitter.event().name("done").data(done));
    }

    @Override
    public boolean error(StreamError error) {
        return send(SseEmitter.event().name("error").data(error));
    }

    @Override
    public void complete() {
        if (closed.compareAndSet(false, true)) {
            emitter.complete();
        }
    }

    private boolean send(SseEmitter.SseEventBuilder event) {
        if (closed.get()) {
            return false;
        }
        try {
            emitter.send(event);
            return true;
        } catch (IOException | IllegalStateException e) {
            closed.set(true); // 화면이 닫힘 — 더 보내지 않는다 (엔진 호출은 계속해서 캐시에는 넣음)
            return false;
        }
    }
}
