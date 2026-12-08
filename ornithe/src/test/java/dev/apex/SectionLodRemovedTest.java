package dev.apex;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SectionLodRemovedTest {
    /**
     * Far sections must be meshed like near ones (plants, rails, torches, ...): the distance-based
     * reduction is gone.
     */
    @Test
    void sectionLodDoesNotExist() {
        assertThrows(
                ClassNotFoundException.class,
                () ->
                        Class.forName(
                                "dev.apex.misc.SectionLod", false, getClass().getClassLoader()));
    }
}
