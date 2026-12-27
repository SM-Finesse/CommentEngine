package com.commentengine.engine.fault;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * [측정 S6] 코멘트 모듈 메모리 고갈 주입. {@code fault} 프로필일 때만 생긴다 (평소에는 이 빈도 경로도 없음).
 * <p>
 * 스위치를 켜면(t0) {@code fault.leak.tick-ms}마다 {@code fault.leak.mb-per-tick} MB씩 메모리를 붙잡고 놓지 않는다.
 * MB는 소수도 된다 — tick 50ms에 1MB면 초당 20MB라 힙 512MB가 30초 안에 차므로, 60~180초를 맞추려면 0.2 같은 값이 필요하다.
 * 힙이 차면 OutOfMemoryError → {@code -XX:+ExitOnOutOfMemoryError}로 프로세스가 끝난다(t_down, docker events로 잰다).
 * MSA(comment-engine)와 독립 앱(엔진 복사본)에 <b>같은 파일</b>이 들어간다.
 * <pre>
 * POST   /fault/memory-leak   켬 (t0를 로그와 응답에 남김). 이미 켜져 있으면 그대로
 * GET    /fault/memory-leak   상태 (켜진 시각, 붙잡은 MB)
 * DELETE /fault/memory-leak   끔 + 붙잡은 것 놓음 (시범용)
 * </pre>
 * 서비스 포트에 열리지만 gateway 경로가 없어 밖에서는 못 부른다. 컨테이너 안에서 부른다:
 * {@code docker compose exec -T <서비스> bash -c "exec 3<>/dev/tcp/localhost/<포트>; printf 'POST /fault/memory-leak HTTP/1.1\r\nHost: x\r\nContent-Length: 0\r\nConnection: close\r\n\r\n' >&3; cat <&3"}
 */
@Profile("fault")
@RestController
public class MemoryLeakFault {

    private static final Logger log = LoggerFactory.getLogger(MemoryLeakFault.class);
    private static final int MB = 1024 * 1024;

    private final double mbPerTick;
    private final int bytesPerTick;
    private final long tickMs;
    /** 붙잡은 메모리. 놓지 않으므로 GC가 거두지 못한다 */
    private final List<byte[]> held = new ArrayList<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "fault-memory-leak");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> task;
    private Instant startedAt;

    public MemoryLeakFault(@Value("${fault.leak.mb-per-tick:1}") double mbPerTick,
                           @Value("${fault.leak.tick-ms:50}") long tickMs) {
        if (mbPerTick < 0.01 || mbPerTick > 64 || tickMs < 1) {
            throw new IllegalArgumentException("fault.leak.mb-per-tick은 0.01 ~ 64, tick-ms는 1 이상");
        }
        this.mbPerTick = mbPerTick;
        this.bytesPerTick = (int) Math.round(mbPerTick * MB);
        this.tickMs = tickMs;
        log.warn("[S6] fault 프로필 — 메모리 고갈 스위치 준비 ({}MB / {}ms). POST /fault/memory-leak 로 켬", mbPerTick, tickMs);
    }

    @PostMapping("/fault/memory-leak")
    public synchronized Map<String, Object> start() {
        if (task == null) {
            startedAt = Instant.now();
            task = timer.scheduleAtFixedRate(this::leak, 0, tickMs, TimeUnit.MILLISECONDS);
            log.warn("[S6] 메모리 고갈 시작 t0={} ({}MB / {}ms)", startedAt, mbPerTick, tickMs);
        }
        return status();
    }

    @GetMapping("/fault/memory-leak")
    public synchronized Map<String, Object> status() {
        return Map.of("running", task != null,
                "started_at", startedAt == null ? "" : startedAt.toString(),
                "held_mb", heldMb(),
                "mb_per_tick", mbPerTick,
                "tick_ms", tickMs);
    }

    @DeleteMapping("/fault/memory-leak")
    public synchronized Map<String, Object> stop() {
        if (task != null) {
            task.cancel(false);
            task = null;
            log.warn("[S6] 메모리 고갈 멈춤 — {}MB 놓음", heldMb());
            held.clear();
            startedAt = null;
        }
        return status();
    }

    /** 붙잡은 양(MB, 정수로 내림) */
    private long heldMb() {
        return (long) held.size() * bytesPerTick / MB;
    }

    private void leak() {
        byte[] block = new byte[bytesPerTick];
        // 페이지마다 한 번씩 써서 실제 메모리(RSS)도 차지하게 한다
        for (int i = 0; i < block.length; i += 4096) {
            block[i] = 1;
        }
        synchronized (this) {
            held.add(block);
        }
    }
}
