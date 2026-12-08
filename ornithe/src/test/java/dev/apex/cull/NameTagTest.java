package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NameTagTest {
    @Test
    void namedAndVisibleIsDrawn() {
        assertTrue(NameTag.drawn(true, true));
    }

    @Test
    void otherwiseNot() {
        assertFalse(NameTag.drawn(true, false));
        assertFalse(NameTag.drawn(false, true));
        assertFalse(NameTag.drawn(false, false));
    }
}
