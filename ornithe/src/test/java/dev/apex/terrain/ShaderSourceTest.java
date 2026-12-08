package dev.apex.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * FIX P0.6: `const` arrays in shaders failed to link on Intel (Celeritas). The terrain shaders use
 * packed integer constants instead.
 */
class ShaderSourceTest {
    private static String field(String name) throws ReflectiveOperationException {
        final Field f = Shaders.class.getDeclaredField(name);
        f.setAccessible(true);
        return (String) f.get(null);
    }

    @Test
    void noShaderDeclaresAConstArray() throws ReflectiveOperationException {
        final Pattern p =
                Pattern.compile("const\\s+\\w+\\s+\\w+\\s*\\[|const\\s+\\w+\\s*\\[\\d*\\]\\s*\\w+");
        for (Field f : Shaders.class.getDeclaredFields()) {
            if (f.getType() == String.class && Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                assertFalse(p.matcher((String) f.get(null)).find(), f.getName());
            }
        }
    }

    @Test
    void quadCornerTableDecodes() throws ReflectiveOperationException {
        final Matcher m = Pattern.compile("const uint CORNER = (\\d+)u;").matcher(field("VERTEX"));
        org.junit.jupiter.api.Assertions.assertTrue(m.find());
        final long v = Long.parseLong(m.group(1));
        final int[] want = {0, 1, 2, 0, 2, 3};
        for (int k = 0; k < 6; k++) {
            assertEquals(want[k], (v >> (2 * k)) & 3, "corner " + k);
        }
    }

    @Test
    void cubeIndexTableDecodes() throws ReflectiveOperationException {
        final Matcher m =
                Pattern.compile("const uvec4 IDX = uvec4\\((\\d+)u, (\\d+)u, (\\d+)u, (\\d+)u\\);")
                        .matcher(field("OCC_VERTEX"));
        org.junit.jupiter.api.Assertions.assertTrue(m.find());
        final int[] want = {
            0, 2, 1, 1, 2, 3, 4, 5, 6, 5, 7, 6, 0, 1, 4, 1, 5, 4, 2, 6, 3, 3, 6, 7, 0, 4, 2, 2, 4,
            6, 1, 3, 5, 3, 7, 5
        };
        for (int i = 0; i < 36; i++) {
            assertEquals(
                    want[i],
                    (Long.parseLong(m.group(i / 10 + 1)) >> (3 * (i % 10))) & 7,
                    "index " + i);
        }
    }
}
