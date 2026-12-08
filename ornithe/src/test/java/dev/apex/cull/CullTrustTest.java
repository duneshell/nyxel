package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CullTrustTest {
    @Test
    void sameCameraAndTickIsTrusted() {
        assertTrue(CullTrust.same(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.25, 100));
    }

    @Test
    void movedCameraIsNotTrusted() {
        assertFalse(CullTrust.same(1.5, 64.0, -3.25, 100, 1.5000001, 64.0, -3.25, 100));
        assertFalse(CullTrust.same(1.5, 64.0, -3.25, 100, 1.5, 64.01, -3.25, 100));
        assertFalse(CullTrust.same(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.0, 100));
    }

    @Test
    void newerTickIsNotTrusted() {
        assertFalse(CullTrust.same(1.5, 64.0, -3.25, 100, 1.5, 64.0, -3.25, 101));
    }
}
