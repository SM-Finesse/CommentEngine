package com.finesse.composite.heavy;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 엔진이 통과시킨 heavy 각주의 겉모양만 다듬는다 (12/6).
 *
 * <p>실제 AI가 "Opener 성향: 상대보다 …"처럼 지표 이름 뒤에 쌍점을 붙여 나열하는 일이 많다. 엔진 검사는 쌍점을 보지 않아
 * 그대로 화면에 나간다. 이름 뒤 쌍점을 주제 조사로 바꾼다 ("Opener 성향은 상대보다 …").
 * "수비 비중: 수비 비중이 …"처럼 쌍점 뒤에 같은 이름이 또 오면 앞의 "이름:"만 뗀다.
 * 내용(방향 말·값)은 건드리지 않는다.
 */
public final class FootnoteTidy {

    private FootnoteTidy() {
    }

    public static String apply(String text, List<String> labels) {
        if (text == null || labels == null) {
            return text;
        }
        String out = text;
        List<String> sorted = labels.stream()
                .filter(l -> l != null && !l.isBlank())
                .map(String::strip)
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
        for (String label : sorted) {
            String q = Pattern.quote(label);
            // "이름: 이름…" → "이름…"
            out = out.replaceAll(q + "\\s*:\\s*(?=" + q + ")", "");
            // "이름: …" → "이름은 …"
            out = out.replaceAll(q + "\\s*:\\s*", Matcher.quoteReplacement(label + PlaystyleExample.topic(label) + " "));
        }
        return out;
    }
}
