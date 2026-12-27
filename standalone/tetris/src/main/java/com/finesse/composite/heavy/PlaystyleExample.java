package com.finesse.composite.heavy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 플레이스타일 챕터의 "묶은 각주 예시" (12/6).
 *
 * <p>엔진 section 틀은 지표마다 예시 문장을 한 줄씩 준다. 플레이스타일은 지표가 4개라 AI가 그대로 옮기면
 * "Opener 성향: … Plonk 성향: …"처럼 같은 말이 네 번 되풀이된다. 모놀리식 prompt.py {@code _playstyle_lines}처럼
 * 방향·강도가 같은 성향을 묶은 문장을 칩이 만들어 description에 예시로 넣는다.
 *
 * <ul>
 *   <li>묶음 순서는 지표가 처음 나온 순서 (입력 순서)</li>
 *   <li>한 문장에 묶음 두 개까지 ("~고,"로 이음). 첫 문장만 비교 기준 말로 시작하고, 다음 문장은 "상대보다"</li>
 *   <li>값은 이름 바로 뒤 괄호에 value_text 그대로 — 엔진 NUMBER 검사는 괄호 안이 value_text와 같으면 통과</li>
 *   <li>서술어는 방향 문장(HeavyDirections.PLAYSTYLE_TAILS)과 같은 말: 짙게·옅게 나타납니다, 조금 짙지만(옅지만) 차이는 크지 않습니다</li>
 * </ul>
 */
public final class PlaystyleExample {

    /** 지표 하나: 이름(label), 값 표기(value_text), 영역(high · low · mid+ · mid- · zero) */
    public record Entry(String label, String valueText, String zone) {
    }

    /** 영역 → [이어 쓸 때, 끝낼 때] */
    private static final Map<String, String[]> TAILS = Map.of(
            "high", new String[] {"짙게 나타나고", "짙게 나타납니다"},
            "low", new String[] {"옅게 나타나고", "옅게 나타납니다"},
            "mid+", new String[] {"조금 짙지만 차이는 크지 않고", "조금 짙지만 차이는 크지 않습니다"},
            "mid-", new String[] {"조금 옅지만 차이는 크지 않고", "조금 옅지만 차이는 크지 않습니다"},
            "zero", new String[] {"상대와 같고", "상대와 같습니다"});

    private PlaystyleExample() {
    }

    /**
     * @param entries 지표들 (입력 순서). 비면 null
     * @param phrase  비교 기준 말 (예: "상대 대비"). null이면 첫 문장도 "상대보다"
     */
    public static String build(List<Entry> entries, String phrase) {
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry e : entries) {
            groups.computeIfAbsent(e.zone(), z -> new ArrayList<>()).add(e);
        }
        List<Map.Entry<String, List<Entry>>> list = new ArrayList<>(groups.entrySet());
        List<String> sentences = new ArrayList<>();
        for (int i = 0; i < list.size(); i += 2) {
            List<Map.Entry<String, List<Entry>>> pair = list.subList(i, Math.min(i + 2, list.size()));
            StringBuilder s = new StringBuilder();
            boolean first = i == 0;
            if (first && phrase != null && !phrase.isBlank()) {
                s.append(phrase.strip()).append(' ');
            }
            for (int j = 0; j < pair.size(); j++) {
                String zone = pair.get(j).getKey();
                boolean last = j == pair.size() - 1;
                if (j > 0) {
                    s.append(", ");
                }
                s.append(names(pair.get(j).getValue())).append(' ');
                if (!"zero".equals(zone) && !(first && phrase != null && !phrase.isBlank())) {
                    s.append("상대보다 ");
                }
                s.append(TAILS.getOrDefault(zone, TAILS.get("zero"))[last ? 1 : 0]);
            }
            sentences.add(s.append('.').toString());
        }
        return String.join(" ", sentences);
    }

    /** "A(+0.08)과 B(+0.09)은", "A(..), B(..)과 C(..)은" — 조사는 앞 이름의 받침으로 */
    static String names(List<Entry> group) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < group.size(); i++) {
            Entry e = group.get(i);
            if (i > 0) {
                s.append(i == group.size() - 1 ? withAnd(group.get(i - 1).label()) + " " : ", ");
            }
            s.append(e.label()).append('(').append(e.valueText()).append(')');
        }
        return s + topic(group.get(group.size() - 1).label());
    }

    private static String withAnd(String prevLabel) {
        return hasBatchim(prevLabel) ? "과" : "와";
    }

    static String topic(String label) {
        return hasBatchim(label) ? "은" : "는";
    }

    /** 마지막 글자가 한글이고 받침이 있으면 true. 한글이 아니면 받침 있음으로 본다 */
    static boolean hasBatchim(String word) {
        char c = word.strip().charAt(word.strip().length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) {
            return true;
        }
        return (c - 0xAC00) % 28 != 0;
    }
}
