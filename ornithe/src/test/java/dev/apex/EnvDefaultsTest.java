package dev.apex;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EnvDefaultsTest {
    @Test
    void nvidiaThreadedOptimisationIsOff() {
        assertEquals("0", EnvDefaults.value("__GL_THREADED_OPTIMIZATIONS"));
    }

    @Test
    void mesaGlthreadStaysOn() {
        assertEquals("true", EnvDefaults.value("mesa_glthread"));
    }
}
