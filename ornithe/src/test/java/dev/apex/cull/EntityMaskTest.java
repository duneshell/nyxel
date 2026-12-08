package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EntityMaskTest {
    @Test
    void hologramBehindWallIsNotHidden() {
        assertFalse(EntityMask.hidden(true, false));
    }

    @Test
    void plainOccludedEntityIsHidden() {
        assertTrue(EntityMask.hidden(false, false));
    }

    @Test
    void seenEntityIsNeverHidden() {
        assertFalse(EntityMask.hidden(false, true));
        assertFalse(EntityMask.hidden(true, true));
    }
}
