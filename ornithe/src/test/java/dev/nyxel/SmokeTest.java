package dev.nyxel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

class SmokeTest {
    @Example
    void runs() {
        assertEquals(4, 2 + 2);
    }

    @Property
    void additionCommutes(@ForAll int a, @ForAll int b) {
        assertEquals(a + b, b + a);
    }
}
