package com.commentengine.engine.prompt;

import com.commentengine.api.Degree;
import com.commentengine.engine.Decoding;
import com.commentengine.engine.check.CheckSettings;
import com.commentengine.engine.check.TemplateKind;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * 틀 3개(sentence · summary · section)를 engine.prompts-dir 에서 시작할 때 한 번 읽는다.
 *
 * <p>파일이 없거나 필수 칸이 없으면 {@link IllegalStateException} — 조용히 빈 틀로 뜨지 않게 한다.
 * 필수 칸: version, system, user, check.length.min · max, decoding.max_tokens (생성 서버의 필수 칸이라 없으면 422)
 */
public final class PromptTemplates {

    private final Map<TemplateKind, Template> templates;

    private PromptTemplates(Map<TemplateKind, Template> templates) {
        this.templates = templates;
    }

    /** dir 의 sentence.yml · summary.yml · section.yml 을 읽는다 */
    public static PromptTemplates load(Path dir) {
        Map<TemplateKind, Template> loaded = new EnumMap<>(TemplateKind.class);
        for (TemplateKind kind : TemplateKind.values()) {
            Path file = dir.resolve(kind.name().toLowerCase(Locale.ROOT) + ".yml");
            loaded.put(kind, read(kind, file));
        }
        return new PromptTemplates(loaded);
    }

    public Template get(TemplateKind kind) {
        return templates.get(kind);
    }

    static Template read(TemplateKind kind, Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("틀 파일이 없음: " + file.toAbsolutePath());
        }
        Object root;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            root = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("틀 파일을 읽지 못함: " + file + " (" + e.getMessage() + ")", e);
        }
        Fields f = new Fields(file, root);

        Fields check = f.map("check", true);
        Fields length = check.map("length", true);
        Fields decoding = f.map("decoding", true);

        return new Template(
                kind,
                f.string("version", true),
                new Decoding(
                        decoding.number("temperature", 0.4),
                        decoding.number("top_p", 0.9),
                        decoding.integer("max_tokens")),
                new CheckSettings(
                        length.integer("min"),
                        length.integer("max"),
                        degreeForbidden(f),
                        f.strings("leak_markers")),
                f.string("system", true),
                f.string("user", true),
                f.string("item_line", false),
                f.string("value_line", false),
                f.map("degree_rules", false).stringMap(),
                f.map("reliability_rules", false).stringMap());
    }

    /** degree_forbidden 의 키(strong 등)를 Degree 로. 모르는 키는 틀 오류 */
    private static Map<Degree, List<String>> degreeForbidden(Fields f) {
        Fields forbidden = f.map("degree_forbidden", false);
        Map<Degree, List<String>> out = new EnumMap<>(Degree.class);
        for (String key : forbidden.keys()) {
            Degree degree;
            try {
                degree = Degree.valueOf(key.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw forbidden.error("degree_forbidden 에 모르는 강도: " + key);
            }
            out.put(degree, forbidden.strings(key));
        }
        return out;
    }

    /** YAML 맵 하나를 칸 이름으로 꺼내는 도우미. 틀린 곳은 파일 이름과 칸 이름을 넣어 알린다 */
    private record Fields(Path file, String path, Map<?, ?> values) {

        Fields(Path file, Object root) {
            this(file, "", asMap(file, "", root));
        }

        private static Map<?, ?> asMap(Path file, String path, Object value) {
            if (value == null) {
                return Map.of();
            }
            if (value instanceof Map<?, ?> m) {
                return m;
            }
            throw new IllegalStateException(file + ": " + (path.isEmpty() ? "파일" : path) + " 이 맵이 아님");
        }

        IllegalStateException error(String message) {
            return new IllegalStateException(file + ": " + message);
        }

        private String name(String key) {
            return path.isEmpty() ? key : path + "." + key;
        }

        Fields map(String key, boolean required) {
            Object v = values.get(key);
            if (v == null && required) {
                throw error("필수 칸이 없음: " + name(key));
            }
            return new Fields(file, name(key), asMap(file, name(key), v));
        }

        String string(String key, boolean required) {
            Object v = values.get(key);
            if (v == null || v.toString().isBlank()) {
                if (required) {
                    throw error("필수 칸이 없음: " + name(key));
                }
                return null;
            }
            if (!(v instanceof String s)) {
                throw error(name(key) + " 가 문자열이 아님");
            }
            return s;
        }

        int integer(String key) {
            Object v = values.get(key);
            if (!(v instanceof Integer i)) {
                throw error(v == null ? "필수 칸이 없음: " + name(key) : name(key) + " 가 정수가 아님");
            }
            return i;
        }

        double number(String key, double fallback) {
            Object v = values.get(key);
            if (v == null) {
                return fallback;
            }
            if (!(v instanceof Number n)) {
                throw error(name(key) + " 가 숫자가 아님");
            }
            return n.doubleValue();
        }

        List<String> strings(String key) {
            Object v = values.get(key);
            if (v == null) {
                return List.of();
            }
            if (!(v instanceof List<?> list) || !list.stream().allMatch(String.class::isInstance)) {
                throw error(name(key) + " 가 문자열 목록이 아님");
            }
            return list.stream().map(String.class::cast).toList();
        }

        List<String> keys() {
            return values.keySet().stream().map(String::valueOf).toList();
        }

        Map<String, String> stringMap() {
            Map<String, String> out = new LinkedHashMap<>();
            for (String key : keys()) {
                out.put(key, string(key, false) == null ? "" : string(key, false));
            }
            return out;
        }
    }
}
