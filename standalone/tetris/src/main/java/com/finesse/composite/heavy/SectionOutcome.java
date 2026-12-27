package com.finesse.composite.heavy;

/**
 * 챕터 하나의 엔진 결과 — ok(문장, 시도 횟수) · failed(시도 횟수) · timeout.
 *
 * @param text     ok일 때 엔진이 만든 각주. 그 밖은 null
 * @param attempts 엔진이 다시 만든 횟수 (timeout은 의미 없음)
 */
public record SectionOutcome(Kind kind, String text, int attempts) {

    public enum Kind { OK, FAILED, TIMEOUT }

    public static SectionOutcome ok(String text, int attempts) {
        return new SectionOutcome(Kind.OK, text, attempts);
    }

    public static SectionOutcome failed(int attempts) {
        return new SectionOutcome(Kind.FAILED, null, attempts);
    }

    public static SectionOutcome timeout() {
        return new SectionOutcome(Kind.TIMEOUT, null, 0);
    }
}
