package dev.apex.misc;

public final class Reload {
    private Reload() {}

    public static volatile int gen;

    public static void done() {
        gen++;
        StillCache.reset();
        Decor.reset();
        LabelBatch.resetMeshes();
        ItemVbo.reset();
    }
}
