package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EntityMaskTest {
    @Test
    void hologramBehindWallLosesItsModelButKeepsItsTag() {
        assertTrue(EntityMask.modelHidden(false));
        assertEquals(EntityMask.TAG_ONLY, EntityMask.verdict(true, EntityMask.modelHidden(false)));
    }

    @Test
    void plainOccludedEntityIsHidden() {
        assertTrue(EntityMask.modelHidden(false));
    }

    @Test
    void seenEntityIsNeverHidden() {
        assertFalse(EntityMask.modelHidden(true));
        assertEquals(EntityMask.DRAW, EntityMask.verdict(true, EntityMask.modelHidden(true)));
    }

    @Test
    void outsideTheFrustumNothingIsDrawn() {
        assertEquals(EntityMask.NONE, EntityMask.verdict(false, true));
        assertEquals(EntityMask.NONE, EntityMask.verdict(false, false));
    }
}
