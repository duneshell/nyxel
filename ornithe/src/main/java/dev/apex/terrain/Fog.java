package dev.apex.terrain;

public final class Fog {
    private Fog() {}

    public static float red, green, blue;
    private static float start, end = 1.0F, density = 1.0F;
    private static int mode = 2048;
    private static boolean fog;

    public static void start(float v) {
        start = v;
    }

    public static void end(float v) {
        end = v;
    }

    public static void density(float v) {
        density = v;
    }

    public static void mode(int v) {
        mode = v;
    }

    public static void enable(boolean v) {
        fog = v;
    }

    public static float fogStart() {
        return start;
    }

    public static float fogEnd() {
        return end;
    }

    public static float fogDensity() {
        return density;
    }

    public static boolean fogEnabled() {
        return fog;
    }

    public static int fogMode() {
        return mode;
    }

    public static volatile float stretch;

    public static float terrainEnd() {
        final float e = fogEnd();
        return fogMode() == 9729 && stretch > e ? stretch : e;
    }

    public static float terrainStart() {
        final float s = fogStart();
        if (s <= 0.0F && fogMode() == 9729) {
            final float e = fogEnd();
            if (e > 0.0F) {
                return e * 0.75F;
            }
        }
        return s;
    }
}
