package dev.apex.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class InitOnceTest {
    @Test
    void failureIsFinalAndNotRetried() {
        final InitOnce g = new InitOnce();
        final int[] calls = {0};
        final RuntimeException boom = new RuntimeException("link failed");
        assertFalse(
                g.tryRun(
                        () -> {
                            calls[0]++;
                            throw boom;
                        }));
        assertTrue(g.failed());
        assertSame(boom, g.cause());
        assertFalse(g.tryRun(() -> calls[0]++));
        assertEquals(1, calls[0]);
    }

    @Test
    void successIsNotAFailure() {
        final InitOnce g = new InitOnce();
        assertTrue(g.tryRun(() -> {}));
        assertFalse(g.failed());
    }
}
