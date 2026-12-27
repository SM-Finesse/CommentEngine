package com.commentengine.engine.check;

import com.commentengine.api.Item;
import com.commentengine.api.ItemValue;
import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 모델이 돌려준 문장의 범용 검사 6종.
 *
 * <p>문자열만 보고 판정한다. 생성 서버를 부르지 않고, 분야 지식도 갖지 않는다.
 * 하나가 실패해도 6종을 모두 돌린다. 상태가 바뀌지 않아 여러 스레드가 함께 써도 된다.
 *
 * <p>항목이 여러 개(summary · section)이면:
 * NUMBER · CHARSET은 모든 항목의 label · value_text를 지우고 보고, MUST_NOT은 모든 항목 낱말의 합집합,
 * DEGREE는 하지 않는다 (어느 절이 어느 강도인지 나눌 수 없음).
 */
public final class SentenceChecker {

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern DIGIT_OR_PAREN = Pattern.compile("[0-9()]");

    /** 문장에 남아 있으면 안 되는 문자 — 라틴, 한자, 가나, 키릴 */
    private static final Set<UnicodeScript> FOREIGN = Set.of(
            UnicodeScript.LATIN,
            UnicodeScript.HAN,
            UnicodeScript.HIRAGANA,
            UnicodeScript.KATAKANA,
            UnicodeScript.CYRILLIC);

    private final CheckSettings settings;

    public SentenceChecker(CheckSettings settings) {
        this.settings = settings;
    }

    /** 항목 하나로 검사 6종을 모두 돌린다. text가 null이면 빈 문장으로 본다 */
    public CheckReport check(String text, Item item, TemplateKind kind) {
        return check(text, List.of(item), kind);
    }

    /** 항목 여러 개로 검사 6종을 모두 돌린다. text가 null이면 빈 문장으로 본다 */
    public CheckReport check(String text, List<Item> items, TemplateKind kind) {
        String sentence = text == null ? "" : text;
        List<CheckResult> results = new ArrayList<>();
        for (CheckCode code : CheckCode.values()) {
            boolean passed = switch (code) {
                case FORMAT -> formatOk(sentence);
                case NUMBER -> numberOk(sentence, items, kind);
                case DEGREE -> items.size() != 1 || degreeOk(sentence, items.get(0));
                case MUST_NOT -> !containsAny(sentence, items.stream()
                        .map(Item::mustNot).filter(Objects::nonNull).flatMap(List::stream).toList());
                case LEAK -> !containsAny(sentence, settings.leakMarkers());
                case CHARSET -> charsetOk(sentence, items);
            };
            results.add(new CheckResult(code, passed));
        }
        return new CheckReport(results);
    }

    private boolean formatOk(String text) {
        if (text.isBlank() || LINE_BREAK.matcher(text).find()) {
            return false;
        }
        int length = text.codePointCount(0, text.length());
        return length >= settings.minLength() && length <= settings.maxLength();
    }

    /**
     * 허용되는 것(label, 괄호로 감싼 value_text)을 지우고 나서 숫자나 괄호가 남으면 실패.
     *
     * <p>괄호 밖 숫자, value_text와 다른 괄호, 겹친 괄호, 짝이 안 맞는 괄호가 모두 여기에 걸린다.
     * label과 인용을 한 번에 왼쪽부터 지우므로, label이 value_text 안에 들어 있어도("점"과 "12점") 인용이 깨지지 않는다.
     * 항목이 여러 개면 괄호 안이 어느 항목이든 그 value_text와 같으면 통과다.
     */
    private static boolean numberOk(String text, List<Item> items, TemplateKind kind) {
        String labels = alternatives(items.stream().flatMap(SentenceChecker::labels));
        if (kind == TemplateKind.SUMMARY && DIGIT.matcher(replace(text, labels)).find()) {
            return false;
        }
        String quotes = items.stream()
                .flatMap(SentenceChecker::valueTexts).filter(v -> v != null && !v.isBlank())
                .map(String::strip).distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(v -> "\\(\\s*" + Pattern.quote(v) + "\\s*\\)")
                .collect(Collectors.joining("|"));
        String rest = replace(text, Stream.of(labels, quotes).filter(s -> !s.isEmpty())
                .collect(Collectors.joining("|")));
        return !DIGIT_OR_PAREN.matcher(rest).find();
    }

    /**
     * 칩이 준 label · direction 글자를 뺀 뒤 금지 표현을 찾는다.
     * 방향 문장 자체에 금지 표현이 있을 수 있어서다 (weak인데 "크게 흔들리지 않는 편입니다").
     * direction은 끝 마침표를 뗀 것으로 지운다 (모델이 마침표 없이 따라 쓰거나 괄호 앞에서 끊어도 지워지게).
     */
    private boolean degreeOk(String text, Item item) {
        Stream<String> own = Stream.of(item.label(), Directions.withoutEndPeriod(item.direction()));
        Stream<String> parts = item.multiValue()   // C7: 값마다의 이름 · 방향 문장도 지운다
                ? item.values().stream().flatMap(v -> Stream.of(v.label(), Directions.withoutEndPeriod(v.direction())))
                : Stream.empty();
        String rest = replace(text, alternatives(Stream.concat(own, parts)));
        return !containsAny(rest, settings.forbiddenFor(item.degree()));
    }

    /** C7: 항목 이름 + 다중 값 이름 */
    private static Stream<String> labels(Item item) {
        return item.multiValue()
                ? Stream.concat(Stream.of(item.label()), item.values().stream().map(ItemValue::label))
                : Stream.of(item.label());
    }

    /** C7: 항목 값 + 다중 값들 */
    private static Stream<String> valueTexts(Item item) {
        return item.multiValue()
                ? Stream.concat(Stream.of(item.valueText()), item.values().stream().map(ItemValue::valueText))
                : Stream.of(item.valueText());
    }

    private static boolean charsetOk(String text, List<Item> items) {
        String rest = replace(text, alternatives(items.stream()
                .flatMap(i -> Stream.concat(labels(i), valueTexts(i)))));
        return rest.codePoints().mapToObj(UnicodeScript::of).noneMatch(FOREIGN::contains);
    }

    /**
     * 글자들을 지우는 정규식. 같은 자리에서 시작하면 긴 쪽을 지운다
     * (label이 direction 안에 들어 있어도 direction이 통째로 지워지게). 빈 글자는 건너뛴다.
     */
    private static String alternatives(Stream<String> literals) {
        return literals
                .filter(s -> s != null && !s.isEmpty())
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
    }

    /** 왼쪽부터 지운다 (지운 자리는 빈칸 하나) */
    private static String replace(String text, String regex) {
        return regex.isEmpty() ? text : text.replaceAll(regex, " ");
    }

    /** 낱말 중 하나라도 들어 있는가 (부분 일치). 빈 낱말은 모든 문장에 걸리므로 건너뛴다 */
    private static boolean containsAny(String text, List<String> words) {
        return words != null
                && words.stream().anyMatch(w -> w != null && !w.isBlank() && text.contains(w));
    }
}
