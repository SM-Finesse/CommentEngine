package com.commentengine.engine;

import java.time.Duration;
import java.util.List;

/**
 * 생성 호출 설정 (config-repo/comment-engine.yml 의 engine.*).
 *
 * @param servers        생성 서버 주소 (engine.servers, 쉼표로 여러 개)
 * @param connectTimeout 연결 제한 시간 (engine.connect-timeout-ms)
 * @param callTimeout    1회 호출 제한 시간 (engine.call-timeout-ms). 남은 시간이 더 짧으면 그만큼
 * @param exclude        연결이 안 된 서버를 빼 두는 시간 (engine.exclude-seconds)
 * @param maxAttempts    장애로 다른 서버에 보내는 횟수 (engine.max-attempts)
 * @param permits        서버 한 대에 한 번에 보내는 수 (engine.gate.permits)
 */
public record GenerationSettings(
        List<String> servers,
        Duration connectTimeout,
        Duration callTimeout,
        Duration exclude,
        int maxAttempts,
        int permits) {

    public GenerationSettings {
        servers = servers.stream().map(String::strip).filter(s -> !s.isEmpty())
                .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
                .toList();
        if (servers.isEmpty()) {
            throw new IllegalArgumentException("생성 서버 주소가 없음 (engine.servers)");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("engine.max-attempts는 1 이상: " + maxAttempts);
        }
    }

    /** "http://a:9200, http://b:9200" 처럼 쉼표로 이은 주소를 나눈다 */
    public static List<String> split(String servers) {
        return List.of(servers.split(","));
    }
}
