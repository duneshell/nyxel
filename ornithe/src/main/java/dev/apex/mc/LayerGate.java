package dev.apex.mc;

/**
 * Who renders a terrain layer: Nyxel unless its terrain shaders failed, then vanilla, with none of
 * Nyxel's per-layer work. Not GL.
 */
final class LayerGate {
    private LayerGate() {}

    static boolean nyxelOwns(boolean terrainFailed) {
        return !terrainFailed;
    }
}
