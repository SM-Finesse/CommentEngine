package com.finesse.chess.calc.preprocess;

import java.util.HashMap;
import java.util.Map;

/**
 * 상대 가명처리 (설계서 4.3절). lichess user id를 처음 만난 순서대로 Player_A, Player_B … (Z 다음은 AA)로 바꾼다.
 * 분석 요청마다 새로 만든다. 닉네임 원문은 결과에 남기지 않는다.
 */
public final class OpponentPseudonymizer {

    private final Map<String, String> names = new HashMap<>();

    public String pseudonym(String opponentId) {
        return names.computeIfAbsent(opponentId.toLowerCase(java.util.Locale.ROOT), k -> "Player_" + letters(names.size()));
    }

    /** 0 → A, 25 → Z, 26 → AA */
    static String letters(int n) {
        StringBuilder sb = new StringBuilder();
        int i = n;
        do {
            sb.insert(0, (char) ('A' + i % 26));
            i = i / 26 - 1;
        } while (i >= 0);
        return sb.toString();
    }

    /** 화면 표시용 가운데 마스킹 — mask_count = max(1, floor(길이 / 3)) */
    public static String mask(String name) {
        int n = name.length();
        int count = Math.max(1, n / 3);
        int start = (n - count) / 2;
        return name.substring(0, start) + "*".repeat(count) + name.substring(Math.min(n, start + count));
    }
}
