package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * FIX P0.7: entity mesh attributes at unaligned offsets (offset 25) can be misread by some drivers.
 */
class LegionAttribTest {
    private static int bytes(int[] a) {
        switch (a[2]) {
            case 5126:
                return a[1] * 4;
            case 5121:
                return a[1];
            case 36255:
                return 4;
            default:
                throw new AssertionError("type " + a[2]);
        }
    }

    @Test
    void everyOffsetIsFourByteAlignedAndInsideTheVertex() {
        final boolean[] used = new boolean[32];
        for (int[] a : Legion.MESH_ATTRIBS) {
            assertEquals(0, a[4] % 4, "attribute " + a[0] + " offset " + a[4]);
            assertTrue(a[4] + bytes(a) <= 32, "attribute " + a[0]);
            for (int b = a[4]; b < a[4] + bytes(a); b++) {
                assertTrue(!used[b], "overlap at byte " + b);
                used[b] = true;
            }
        }
    }

    @Test
    void theVertexShaderReadsExactlyTheseAttributes() throws ReflectiveOperationException {
        final Field f = Legion.class.getDeclaredField("VS");
        f.setAccessible(true);
        final Matcher m = Pattern.compile("location = (\\d+)\\) in").matcher((String) f.get(null));
        final TreeSet<Integer> shader = new TreeSet<>();
        while (m.find()) {
            shader.add(Integer.parseInt(m.group(1)));
        }
        final TreeSet<Integer> java = new TreeSet<>();
        java.add(4);
        for (int[] a : Legion.MESH_ATTRIBS) {
            java.add(a[0]);
        }
        assertEquals(java, shader);
    }
}
