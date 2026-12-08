package dev.apex.mc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PosListTest {
    @Test
    void threeHundredChestsAreAllKept() {
        final PosList<String> l = new PosList<>();
        for (int i = 0; i < 300; i++) {
            l.add(i * 7, "c" + i);
        }
        assertEquals(300, l.size());
        assertEquals("c299", l.get(299));
        assertEquals(299 * 7, l.cell(299));
    }

    @Test
    void clearResetsSize() {
        final PosList<String> l = new PosList<>();
        l.add(1, "a");
        l.clear();
        assertEquals(0, l.size());
    }
}
