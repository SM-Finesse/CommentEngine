package com.commentengine.engine.check;

import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 검사 전에 모델 문장의 겉모양만 다듬는다 (12/3 실제 AI 확인 후 추가).
 *
 * <p>실제 AI가 요약을 "- 항목" 목록이나 여러 줄로 써서 FORMAT 검사에서 매번 떨어졌다.
 * 내용은 그대로 두고 줄 앞 목록 기호를 떼고, 줄들을 빈칸 하나로 잇고, 겹친 빈칸을 하나로 줄인다.
 * 문자열만 보므로 분야 지식이 없다. 길이·숫자 등 나머지 검사는 다듬은 문장으로 그대로 한다.
 */
public final class Tidy {

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    /** 줄 앞 목록 기호: "- ", "* ", "• ", "· ", "1. ", "1) " (기호 뒤 빈칸이 있어야 함 — "-3%" 같은 값은 그대로) */
    private static final Pattern LIST_MARK = Pattern.compile("^(?:[-*•·]|\\d{1,2}[.)])\\s+");
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0]+");

    private Tidy() {
    }

    /** null은 null 그대로 */
    public static String apply(String text) {
        if (text == null) {
            return null;
        }
        String joined = LINE_BREAK.splitAsStream(text)
                .map(String::strip)
                .map(line -> LIST_MARK.matcher(line).replaceFirst(""))
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining(" "));
        return SPACES.matcher(joined).replaceAll(" ").strip();
    }
}
