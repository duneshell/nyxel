package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class FirstSightTest {
    /**
     * Vanilla draws a new entity in the frame it appears: no class may withhold entities under a
     * per-frame budget.
     */
    @Test
    void noAdmissionDecision() {
        for (String n : new String[] {"dev.apex.misc.FirstSight", "dev.apex.misc.Tableau"}) {
            final Class<?> c;
            try {
                c = Class.forName(n);
            } catch (ClassNotFoundException gone) {
                continue;
            }
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                assertNotEquals("admit", m.getName(), n);
                assertNotEquals("admitPlayer", m.getName(), n);
            }
        }
    }
}
