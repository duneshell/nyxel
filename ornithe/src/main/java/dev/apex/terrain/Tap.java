package dev.apex.terrain;

import java.util.concurrent.ConcurrentLinkedQueue;

public final class Tap {
    private Tap() {}

    public static final ConcurrentLinkedQueue<int[]> SECTIONS = new ConcurrentLinkedQueue<>();
    public static volatile boolean sectionsWanted;

    static void section(int x, int y, int z, boolean removed) {
        if (sectionsWanted) {
            SECTIONS.add(new int[] {x, y, z, removed ? 1 : 0});
        }
    }

    public static double camX, camY, camZ;
    public static final float[] MODEL_VIEW = new float[16], PROJECTION = new float[16];
    public static long drawn;

    static void camera(
            double x, double y, double z, java.nio.FloatBuffer mv, java.nio.FloatBuffer proj) {
        camX = x;
        camY = y;
        camZ = z;
        mv.duplicate().get(MODEL_VIEW);
        proj.duplicate().get(PROJECTION);
        drawn++;
    }
}
