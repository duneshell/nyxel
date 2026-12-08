package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Set;
import org.junit.jupiter.api.Test;

class TableauNoReplayTest {
    private static boolean has(String cls, Set<String> names) throws Exception {
        for (java.lang.reflect.Method m : Class.forName(cls, false, TableauNoReplayTest.class.getClassLoader()).getDeclaredMethods()) {
            if (names.contains(m.getName())) {
                return true;
            }
        }
        return false;
    }

    /** Vanilla's render code runs for every entity every frame: no hook may replay or re-pose a recorded draw of a live entity. */
    @Test
    void noLiveEntityReplayHook() throws Exception {
        assertFalse(has("dev.apex.misc.Tableau", Set.of("lane", "begin", "beginPlayer", "beginMob", "beginCart")));
        assertFalse(has("dev.apex.mixin.LivingEntityRendererMixin", Set.of("apex$tableau", "apex$playerTableau", "apex$mobTableau")));
        assertFalse(has("dev.apex.mixin.EntityRenderDispatcherMixin", Set.of("apex$cart", "apex$cartEnd")));
    }
}
