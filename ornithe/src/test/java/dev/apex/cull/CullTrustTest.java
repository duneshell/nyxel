package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CullTrustTest {
    @Test
    void sameCameraAndTickIsTrusted() {
        assertTrue(CullTrust.within(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.25, 100, 0.0));
    }

    @Test
    void cameraMovedWithinTheToleranceIsTrusted() {
        assertTrue(
                CullTrust.within(
                        1.5,
                        64.0,
                        -3.25,
                        100,
                        1.5 + CullTrust.TOLERANCE,
                        64.0 - CullTrust.TOLERANCE,
                        -3.25,
                        100,
                        0.0));
        assertTrue(CullTrust.within(1.5, 64.0, -3.25, 100, 1.5000001, 64.0, -3.25, 100, 0.0));
    }

    @Test
    void cameraMovedBeyondTheToleranceIsNotTrusted() {
        assertFalse(
                CullTrust.within(
                        1.5,
                        64.0,
                        -3.25,
                        100,
                        1.5 + CullTrust.TOLERANCE + 1e-6,
                        64.0,
                        -3.25,
                        100,
                        0.0));
        assertFalse(CullTrust.within(1.5, 64.0, -3.25, 100, 1.5, 64.0 + 1.0, -3.25, 100, 0.0));
        assertFalse(CullTrust.within(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.0 + 0.5, 100, 0.0));
    }

    @Test
    void theBoxShiftUsesUpTheTolerance() {
        assertTrue(CullTrust.within(0.0, 0.0, 0.0, 5, 0.1, 0.0, 0.0, 5, 0.15));
        assertFalse(CullTrust.within(0.0, 0.0, 0.0, 5, 0.1, 0.0, 0.0, 5, 0.2));
        assertFalse(
                CullTrust.within(0.0, 0.0, 0.0, 5, 0.0, 0.0, 0.0, 5, CullTrust.TOLERANCE + 0.01));
    }

    @Test
    void newerTickIsNotTrusted() {
        assertFalse(CullTrust.within(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.25, 101, 0.0));
    }
}
