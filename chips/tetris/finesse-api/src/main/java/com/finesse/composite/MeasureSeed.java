package com.finesse.composite;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Random;

/**
 * 측정용 난수 씨앗 (설정 measure.seed, 기본 비어 있음 = 끔). MSA 논문 측정 조건 고정 문서 9절.
 * <p>
 * 칩이 비교 기준 표현을 무작위로 고르는 곳(light 개별 · 기본 코멘트, heavy 비교 챕터)에서 쓴다. 켜면 요청마다
 * (기준 씨앗, 자리, 유저, 통계 시각 …)으로 새 {@link Random}을 만든다 — 한 줄로 이어지는 난수를 나눠 쓰지 않으므로
 * 요청 순서 · 동시 요청과 상관없이 같은 입력이면 같은 표현을 고른다.
 */
public final class MeasureSeed {

    private MeasureSeed() {
    }

    /** 설정 글자 → 씨앗. 비어 있으면 null(끔), 정수가 아니면 칩이 뜨지 않게 IllegalArgumentException */
    public static Long parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("measure.seed는 정수: " + text, e);
        }
    }

    /** 기준 씨앗과 자리 이름들로 만든 난수 (같은 값이면 늘 같은 순서) */
    public static Random random(long seed, String... parts) {
        StringBuilder sb = new StringBuilder(Long.toString(seed));
        for (String p : parts) {
            sb.append('\n').append(p);
        }
        byte[] h = sha256(sb.toString());
        long v = 0;
        for (int i = 0; i < 8; i++) {
            v = (v << 8) | (h[i] & 0xff);
        }
        return new Random(v);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // 모든 JDK에 있음
        }
    }
}
