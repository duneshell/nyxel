package dev.apex.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class PagePoolTest {
    @Test
    void writtenPageIsNotReusedBeforeReap() {
        final PagePool p = new PagePool(4);
        final int a = p.free.alloc(1);
        p.abandon(a, 1, true, 10, 0L);
        assertNotEquals(a, p.free.alloc(1));
        p.reap(10 + 4, 4, f -> true);
        assertEquals(a, p.free.alloc(1));
    }

    @Test
    void unwrittenPageIsReusedAtOnce() {
        final PagePool p = new PagePool(4);
        final int a = p.free.alloc(1);
        p.abandon(a, 1, false, 10, 0L);
        assertEquals(a, p.free.alloc(1));
    }

    @Test
    void heldPageWaitsForFence() {
        final PagePool p = new PagePool(1);
        final int a = p.free.alloc(1);
        p.abandon(a, 1, true, 0, 7L);
        p.reap(100, 4, f -> false);
        assertEquals(-1, p.free.alloc(1));
        p.reap(100, 4, f -> true);
        assertEquals(a, p.free.alloc(1));
    }
}
