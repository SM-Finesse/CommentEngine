package com.commentengine.engine.prompt;

import com.commentengine.api.EngineContext;
import com.commentengine.api.Item;
import com.commentengine.api.ItemValue;
import com.commentengine.api.Section;
import com.commentengine.engine.Message;
import com.commentengine.engine.check.Directions;
import com.commentengine.engine.check.TemplateKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 틀의 {{…}} 칸을 요청 값으로 채워 메시지 두 개(system, user)를 만든다 (설계서 6장 2단계).
 * 채우는 규칙은 config-repo/prompts/README.md 2장 표 그대로.
 *
 * <ul>
 *   <li>"그 줄을 지움": 비어 있으면 줄째 지우는 칸이 빈 값이거나, 채운 줄이 공백뿐이면 그 줄을 뺀다</li>
 *   <li>틀에 모르는 칸이나 짝이 안 맞는 {{ 가 있으면 {@link IllegalStateException} (틀이 잘못됨)</li>
 *   <li>요청 값은 한 번만 넣고 다시 읽지 않는다. 값 안에 {{ 가 있어도 틀 오류로 보지 않는다</li>
 * </ul>
 */
public final class PromptBuilder {

    private static final Pattern SLOT = Pattern.compile("\\{\\{\\s*([a-z_.]+)\\s*}}");
    /** 값이 비면 그 줄을 통째로 지우는 칸 */
    private static final Set<String> DROP_LINE_IF_EMPTY =
            Set.of("context.rules", "item.rules", "reliability_rule", "meaning", "section.description");
    private static final String DEFAULT_CONTEXT_NAME = "이 페이지";
    private static final String INSUFFICIENT = "insufficient";

    private final PromptTemplates templates;

    public PromptBuilder(PromptTemplates templates) {
        this.templates = templates;
    }

    /** light 항목 하나의 한 문장 */
    public List<Message> sentence(EngineContext context, Item item) {
        Template t = templates.get(TemplateKind.SENTENCE);
        Map<String, String> v = common(context);
        v.putAll(itemValues(item));
        v.put("item.rules", bullets(item.rules()));
        v.put("degree_rule", degreeRule(t, item));
        v.put("reliability_rule", t.reliabilityRules().getOrDefault(nullToEmpty(item.reliability()), ""));
        return messages(t, v);
    }

    /** light 항목 여러 개의 요약 */
    public List<Message> summary(EngineContext context, List<Item> items) {
        Template t = templates.get(TemplateKind.SUMMARY);
        Map<String, String> v = common(context);
        v.put("items", itemLines(t, items));
        v.put("reliability_rule", anyInsufficient(t, items));
        return messages(t, v);
    }

    /** section 하나의 글 */
    public List<Message> section(EngineContext context, Section section, List<Item> items) {
        Template t = templates.get(TemplateKind.SECTION);
        Map<String, String> v = common(context);
        v.put("section.title", nullToEmpty(section.title()));
        v.put("section.description", nullToEmpty(section.description()));
        v.put("items", itemLines(t, items));
        v.put("reliability_rule", anyInsufficient(t, items));
        return messages(t, v);
    }

    private static List<Message> messages(Template t, Map<String, String> values) {
        return List.of(
                Message.system(fill(t, "system", t.system(), values)),
                Message.user(fill(t, "user", t.user(), values)));
    }

    private static Map<String, String> common(EngineContext context) {
        Map<String, String> v = new HashMap<>();
        String name = context == null ? null : context.name();
        v.put("context.name", name == null || name.isBlank() ? DEFAULT_CONTEXT_NAME : name.strip());
        v.put("context.rules", bullets(context == null ? null : context.rules()));
        return v;
    }

    private static Map<String, String> itemValues(Item item) {
        Map<String, String> v = new HashMap<>();
        v.put("label", nullToEmpty(item.label()));
        v.put("meaning", nullToEmpty(item.meaning()));
        v.put("value_text", nullToEmpty(item.valueText()));
        // C7: 다중 값 항목은 value_text가 없을 수 있다 → 괄호째 뺀다
        v.put("value_paren", item.valueText() == null || item.valueText().isBlank()
                ? "" : " (" + item.valueText().strip() + ")");
        v.put("direction", Directions.withoutEndPeriod(item.direction()));
        return v;
    }

    /** 항목마다 item_line 을 채운 줄, 입력 순서대로 */
    private static String itemLines(Template t, List<Item> items) {
        if (t.itemLine() == null) {
            throw new IllegalStateException(t.kind() + " 틀에 item_line 이 없음");
        }
        List<String> lines = new ArrayList<>();
        for (Item item : items) {
            lines.add(fill(t, "item_line", t.itemLine(), itemValues(item)));
            if (item.multiValue()) {
                lines.add(valueLines(t, item));
            }
        }
        return String.join("\n", lines);
    }

    /** C7: 다중 값 항목의 값마다 value_line 한 줄 (입력 순서대로) */
    private static String valueLines(Template t, Item item) {
        if (t.valueLine() == null) {
            throw new IllegalStateException(t.kind() + " 틀에 value_line 이 없음 (다중 값 항목 " + item.key() + ")");
        }
        List<String> lines = new ArrayList<>();
        for (ItemValue value : item.values()) {
            Map<String, String> v = new HashMap<>();
            v.put("value_label", nullToEmpty(value.label()));
            v.put("value_text", nullToEmpty(value.valueText()));
            v.put("value_direction", Directions.withoutEndPeriod(value.direction()));
            lines.add(fill(t, "value_line", t.valueLine(), v));
        }
        return String.join("\n", lines);
    }

    private static String degreeRule(Template t, Item item) {
        String key = item.degree().name().toLowerCase(Locale.ROOT);
        String rule = t.degreeRules().get(key);
        if (rule == null) {
            throw new IllegalStateException(t.kind() + " 틀의 degree_rules 에 " + key + " 가 없음");
        }
        return rule;
    }

    /** 항목 중 하나라도 insufficient 면 그 줄을 넣는다 */
    private static String anyInsufficient(Template t, List<Item> items) {
        boolean any = items.stream().anyMatch(i -> INSUFFICIENT.equals(i.reliability()));
        return any ? t.reliabilityRules().getOrDefault(INSUFFICIENT, "") : "";
    }

    /** 규칙 목록 → 한 줄에 하나, 앞에 "- ". 빈 규칙은 뺀다 */
    private static String bullets(List<String> rules) {
        if (rules == null) {
            return "";
        }
        return String.join("\n", rules.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(r -> "- " + r.strip())
                .toList());
    }

    /** 틀 본문을 줄 단위로 채운다 */
    static String fill(Template t, String field, String text, Map<String, String> values) {
        List<String> out = new ArrayList<>();
        for (String line : text.strip().split("\n", -1)) {
            Matcher m = SLOT.matcher(line);
            StringBuilder filled = new StringBuilder();
            boolean hadSlot = false;
            boolean drop = false;
            while (m.find()) {
                hadSlot = true;
                String name = m.group(1);
                String value = values.get(name);
                if (value == null) {
                    throw new IllegalStateException(t.kind() + " 틀 " + field + " 에 모르는 칸: {{" + name + "}}");
                }
                if (value.isBlank() && DROP_LINE_IF_EMPTY.contains(name)) {
                    drop = true;
                }
                m.appendReplacement(filled, Matcher.quoteReplacement(value));
            }
            m.appendTail(filled);
            // 칸을 뺀 틀 글자에 {{ · }} 가 남았으면 짝이 안 맞는 칸이다 (요청 값은 보지 않음)
            String templateRest = SLOT.matcher(line).replaceAll("");
            if (templateRest.contains("{{") || templateRest.contains("}}")) {
                throw new IllegalStateException(t.kind() + " 틀 " + field + " 에 잘못된 칸: " + line.strip());
            }
            if (drop || (hadSlot && filled.toString().isBlank())) {
                continue;
            }
            out.add(filled.toString().stripTrailing());
        }
        return String.join("\n", out);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
