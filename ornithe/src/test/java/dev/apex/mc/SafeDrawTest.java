package dev.apex.mc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SafeDrawTest {
    /** Mimics BufferBuilder: begin while building throws, end while idle throws. */
    static final class Fake {
        boolean building;

        void begin() {
            if (building) {
                throw new IllegalStateException("Already building!");
            }
            building = true;
        }

        void end() {
            if (!building) {
                throw new IllegalStateException("Not building!");
            }
            building = false;
        }

        void clear() {}
    }

    @Test
    void throwingModelDoesNotPoisonTheNextBlock() {
        final Fake f = new Fake();
        f.begin();
        SafeDraw.abort(f::end, f::clear);
        assertFalse(f.building);
        assertDoesNotThrow(f::begin);
    }

    @Test
    void clearRunsEvenIfEndThrows() {
        final boolean[] cleared = {false};
        assertThrows(
                IllegalStateException.class,
                () ->
                        SafeDraw.abort(
                                () -> {
                                    throw new IllegalStateException();
                                },
                                () -> cleared[0] = true));
        assertFalse(!cleared[0]);
    }
}
