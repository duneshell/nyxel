package dev.apex.mc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LayerGateTest {
    @Test
    void nyxelOwnsLayerUntilShadersFail() {
        assertTrue(LayerGate.nyxelOwns(false));
        assertFalse(LayerGate.nyxelOwns(true));
    }
}
