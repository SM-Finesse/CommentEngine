package com.commentengine.engine;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 측정용 설정 (config-repo/comment-engine.yml 의 engine.measure.*). 둘 다 기본은 꺼짐 — 끄면 지금과 똑같이 돈다.
 * <ul>
 *   <li>{@code seed}: 있으면 생성 서버에 seed 칸을 함께 보낸다. 값은 (이 seed, 보내는 프롬프트, 몇 번째로 만드는지)로
 *       정해서, 같은 입력이면 요청 순서 · 동시 요청과 상관없이 같은 seed가 나가고, 검사 실패로 다시 만들 때는 seed가 바뀐다.
 *       생성 서버가 seed 칸을 받는 버전이어야 한다 (받지 않는 버전은 422)</li>
 *   <li>{@code logPrompts}: 켜면 생성 서버에 보내는 프롬프트를 그대로 로그에 남긴다 (로거 {@value #PROMPT_LOGGER}).
 *       sha256은 seed를 뺀 몸통으로 계산해서, 두 구조가 같은 프롬프트를 보냈는지 해시만으로 견줄 수 있다</li>
 * </ul>
 *
 * @param seed       측정용 기준 seed. null이면 보내지 않음 (engine.measure.seed)
 * @param logPrompts 프롬프트 로그 (engine.measure.log-prompts)
 */
public record MeasureSettings(Long seed, boolean logPrompts) {

    /** 프롬프트 로그를 따로 모을 수 있게 로거 이름을 나눈다 */
    public static final String PROMPT_LOGGER = "measure.prompt";

    /** 측정 옵션을 모두 끈 상태 (운영 기본값) */
    public static final MeasureSettings OFF = new MeasureSettings(null, false);

    /** 설정 글자 → seed. 비어 있으면 null(끔), 정수가 아니면 엔진이 뜨지 않게 IllegalArgumentException */
    public static Long parseSeed(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("engine.measure.seed는 정수: " + text, e);
        }
    }

    public boolean seedOn() {
        return seed != null;
    }

    /**
     * 생성 서버에 보낼 seed (0 이상 2^31 미만 — 생성 서버가 받는 범위).
     *
     * @param prompt seed를 빼고 만든 몸통 (메시지 · 디코딩)
     * @param write  몇 번째로 만드는지 (처음 1, 다시 만들 때 2 · 3)
     */
    public int seedFor(String prompt, int write) {
        if (seed == null) {
            throw new IllegalStateException("측정용 seed가 꺼져 있음");
        }
        byte[] h = sha256(seed + "\n" + write + "\n" + prompt);
        int v = ((h[0] & 0xff) << 24) | ((h[1] & 0xff) << 16) | ((h[2] & 0xff) << 8) | (h[3] & 0xff);
        return v & 0x7fffffff;
    }

    /** 몸통의 sha256 (16진수 소문자) */
    public static String sha256Hex(String text) {
        return HexFormat.of().formatHex(sha256(text));
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // 모든 JDK에 있음
        }
    }
}
