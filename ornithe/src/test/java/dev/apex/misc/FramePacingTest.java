package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FramePacingTest {
    @Test
    void noWaitWhenHitchlessIsOff() {
        assertEquals(0L, FramePacing.waitNs(false, false, 1_000L, 1_100L));
    }

    @Test
    void noWaitWhenHitchlessIsDead() {
        assertEquals(0L, FramePacing.waitNs(true, true, 1_000L, 1_100L));
    }

    @Test
    void activeWaitsOutTheGap() {
        assertEquals(300_000L, FramePacing.waitNs(true, false, 1_000L, 101_000L));
        assertEquals(0L, FramePacing.waitNs(true, false, 1_000L, 900_000L));
    }
}
