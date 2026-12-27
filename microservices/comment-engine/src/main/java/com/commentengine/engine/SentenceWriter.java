package com.commentengine.engine;

import com.commentengine.api.Item;
import com.commentengine.engine.check.CheckCode;
import com.commentengine.engine.check.CheckReport;
import com.commentengine.engine.check.SentenceChecker;
import com.commentengine.engine.check.TemplateKind;
import com.commentengine.engine.check.Tidy;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 한 문장 만들기 = 생성 + 검사 + 다시 만들기 (설계서 6장 4·5단계). light · section이 같이 쓴다.
 * <ul>
 *   <li>처음 1번 + 다시 2번 = 최대 3번. 검사를 통과하면 바로 끝</li>
 *   <li>다시 만들 때는 같은 메시지 그대로 (temperature가 0이 아니라 매번 다르게 나옴. 측정용 seed가 켜져 있으면
 *       몇 번째인지로 seed를 바꿈 — {@link MeasureSettings})</li>
 *   <li>다시 만들기 전에 마감까지 1초 미만이면 그만두고 실패(text null) — 에러가 아님</li>
 *   <li>생성 장애({@link EngineFailure})는 잡지 않고 그대로 올린다 (요청 전체를 그 에러로)</li>
 * </ul>
 * 검사 실패로는 다른 서버에 보내지 않는다. 서버 고르기는 {@link GenerationClient}가 알아서 한다.
 */
public final class SentenceWriter {

    private static final Logger log = LoggerFactory.getLogger(SentenceWriter.class);

    /** 처음 1번 + 다시 2번 */
    static final int MAX_WRITES = 3;
    private static final Duration MIN_REMAINING = Duration.ofSeconds(1);

    private final GenerationClient client;

    public SentenceWriter(GenerationClient client) {
        this.client = client;
    }

    /**
     * @param text     통과한 문장. 끝내 못 넘었으면 null
     * @param attempts 생성한 횟수
     * @param checks   떨어진 검사 코드별 횟수 (CheckCode 순서)
     */
    public record Written(String text, int attempts, Map<CheckCode, Integer> checks) {

        public boolean passed() {
            return text != null;
        }
    }

    /**
     * @param items 검사할 항목 (sentence는 그 항목 하나, summary · section은 전부)
     * @param label 로그에 남길 이름 (항목 key 또는 summary 등)
     * @throws EngineFailure 생성 장애
     */
    public Written write(List<Message> messages, Decoding decoding, SentenceChecker checker,
                         List<Item> items, TemplateKind kind, GenerationKind generationKind, Instant deadline,
                         String label) {
        Map<CheckCode, Integer> checks = new EnumMap<>(CheckCode.class);
        int attempts = 0;
        while (attempts < MAX_WRITES) {
            if (attempts > 0 && Duration.between(Instant.now(), deadline).compareTo(MIN_REMAINING) < 0) {
                log.info("[{}] 다시 만들 시간이 없음 ({}번 만듦)", label, attempts);
                break;
            }
            // 몇 번째인지 넘긴다 — 측정용 seed가 켜져 있으면 다시 만들 때 seed가 바뀌어야 다른 문장이 나온다
            Generated generated = client.generate(generationKind, messages, decoding, deadline, attempts + 1);
            attempts++;
            String text = Tidy.apply(generated.text());
            CheckReport report = checker.check(text, items, kind);
            if (report.passed()) {
                return new Written(text, attempts, checks);
            }
            List<CheckCode> failed = report.failedCodes();
            failed.forEach(code -> checks.merge(code, 1, Integer::sum));
            log.info("[{}] 검사 실패 {} ({}번째): {}", label, failed, attempts, generated.text());
        }
        return new Written(null, attempts, checks);
    }
}
