package dev.apex.terrain;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * FIX P0.8: a draw built from gl_VertexID needs attribute 0 enabled in its VAO on
 * compatibility-profile drivers. A source scan: every file that creates a VAO also enables
 * attribute 0 or uses Gpu.emptyVao().
 */
class EmptyVaoTest {
    private static Path root() {
        Path p = Paths.get("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("ornithe/src/main/java"))) {
            p = p.getParent();
        }
        return p.resolve("ornithe/src/main/java");
    }

    @Test
    void everyVaoEnablesAttributeZero() throws IOException {
        final List<Path> files;
        try (Stream<Path> s = Files.walk(root())) {
            files = s.filter(f -> String.valueOf(f).endsWith(".java")).collect(Collectors.toList());
        }
        int checked = 0;
        for (Path f : files) {
            final String src =
                    new String(Files.readAllBytes(f), java.nio.charset.StandardCharsets.UTF_8);
            if (!src.contains("glGenVertexArrays()") && !src.contains("genVao.invoke()")) {
                continue;
            }
            checked++;
            final boolean ok =
                    src.contains("emptyVao()")
                            || src.contains("HitchVao.create()")
                            || src.contains("glEnableClientState(32884)")
                            || src.contains("new int[] {0, 1, 2, 3, 5, 6}")
                            || src.matches("(?s).*EnableVertexAttribArray\\((0|a|a\\[0\\])\\).*")
                            || src.contains("enableAttrib.invoke(0)")
                            || src.contains("enableAttrib.invoke(a)");
            assertTrue(ok, f.getFileName() + " creates a VAO and never enables attribute 0");
        }
        assertTrue(checked >= 4, "scan found " + checked + " files");
    }
}
