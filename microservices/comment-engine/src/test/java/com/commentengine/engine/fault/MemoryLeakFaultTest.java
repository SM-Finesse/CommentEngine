package com.commentengine.engine.fault;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;

/** [측정 S6] 메모리 고갈 스위치 */
class MemoryLeakFaultTest {

    @Test
    void fault_프로필에서만_생긴다() {
        assertThat(MemoryLeakFault.class.getAnnotation(Profile.class).value()).containsExactly("fault");
    }

    @Test
    void 켜면_tick마다_붙잡고_끄면_놓는다() throws Exception {
        MemoryLeakFault fault = new MemoryLeakFault(1, 10);
        assertThat(fault.status()).containsEntry("running", false).containsEntry("held_mb", 0L);

        Map<String, Object> on = fault.start();
        assertThat(on).containsEntry("running", true);
        String t0 = (String) on.get("started_at");
        assertThat(t0).isNotEmpty();
        Thread.sleep(200);
        assertThat((Long) fault.status().get("held_mb")).isGreaterThanOrEqualTo(5L);
        // 다시 켜도 t0는 그대로
        assertThat(fault.start()).containsEntry("started_at", t0);

        assertThat(fault.stop()).containsEntry("running", false).containsEntry("held_mb", 0L);
    }

    @Test
    void MB는_소수도_받는다() throws Exception {
        MemoryLeakFault fault = new MemoryLeakFault(0.25, 5);
        assertThat(fault.status()).containsEntry("mb_per_tick", 0.25);
        fault.start();
        Thread.sleep(200);
        fault.stop();
    }
}
