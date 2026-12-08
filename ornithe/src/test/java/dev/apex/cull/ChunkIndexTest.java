package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class ChunkIndexTest {
    @Test
    void negativeCoordinatesAreDistinct() {
        final ChunkIndex<String> i = new ChunkIndex<>();
        i.put(-1, 0, "a");
        i.put(0, -1, "b");
        i.put(-1, -1, "c");
        assertEquals("a", i.get(-1, 0));
        assertEquals("b", i.get(0, -1));
        assertEquals("c", i.get(-1, -1));
        assertNull(i.get(0, 0));
    }

    @Test
    void removeAndClear() {
        final ChunkIndex<String> i = new ChunkIndex<>();
        i.put(1, 2, "a");
        i.put(3, 4, "b");
        i.remove(1, 2);
        assertNull(i.get(1, 2));
        i.clear();
        assertNull(i.get(3, 4));
    }
}
