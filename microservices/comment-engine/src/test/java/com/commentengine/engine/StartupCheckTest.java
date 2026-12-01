package com.commentengine.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** 틀이 잘못되면 요청 때가 아니라 엔진이 뜰 때 실패한다 */
class StartupCheckTest {

    static final Path PROMPTS = Path.of("../../config-repo/prompts");

    private static Throwable start(Path promptsDir) {
        return catchThrowable(() -> {
            // 명령줄 인자로 넘긴다 (properties()는 기본값이라 config-repo의 engine.prompts-dir에 덮인다)
            try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(CommentEngineApplication.class)
                    .run("--server.port=0", "--engine.prompts-dir=" + promptsDir.toAbsolutePath())) {
                // 떴다면 바로 닫는다
            }
        });
    }

    private static Throwable rootCause(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null) {
            c = c.getCause();
        }
        return c;
    }

    @Test
    void 레포의_틀이면_뜬다() {
        assertThat(start(PROMPTS)).isNull();
    }

    @Test
    void 틀_폴더가_없으면_뜨지_않는다(@TempDir Path dir) {
        Throwable t = start(dir.resolve("nope"));

        assertThat(t).isNotNull();
        assertThat(rootCause(t)).isInstanceOf(IllegalStateException.class).hasMessageContaining("sentence.yml");
    }

    @Test
    void 틀에_모르는_칸이_있으면_뜨지_않는다(@TempDir Path dir) throws IOException {
        for (String name : List.of("sentence.yml", "summary.yml", "section.yml")) {
            Files.copy(PROMPTS.resolve(name), dir.resolve(name));
        }
        Path section = dir.resolve("section.yml");
        String s = Files.readString(section, StandardCharsets.UTF_8);
        Files.writeString(section, s.replace("챕터: {{section.title}}", "챕터: {{section.nothing}}"), StandardCharsets.UTF_8);

        Throwable t = start(dir);

        assertThat(t).isNotNull();
        assertThat(rootCause(t)).isInstanceOf(IllegalStateException.class).hasMessageContaining("section.nothing");
    }
}
