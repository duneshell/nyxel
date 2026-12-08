package dev.apex.misc;

import java.nio.FloatBuffer;

public final class LightCache {
    private LightCache() {}

    private static final float[] last = new float[7 * 4];
    private static int valid;
    private static int calls;
    private static int cmFace, cmMode;
    private static boolean cmValid;

    public static void invalidate() {
        valid = 0;
        cmValid = false;
    }

    private static void tick() {
        if ((++calls & 1023) == 0) {
            invalidate();
        }
    }

    private static void send(int slot, FloatBuffer b, boolean model, int light, int pname) {
        final int o = slot * 4, p = b.position();
        if ((valid >> slot & 1) != 0
                && b.remaining() >= 4
                && last[o] == b.get(p)
                && last[o + 1] == b.get(p + 1)
                && last[o + 2] == b.get(p + 2)
                && last[o + 3] == b.get(p + 3)) {
            return;
        }
        if (model) {
            org.lwjgl.opengl.GL11.glLightModel(pname, b);
        } else {
            org.lwjgl.opengl.GL11.glLight(light, pname, b);
        }
        if (b.remaining() >= 4) {
            last[o] = b.get(p);
            last[o + 1] = b.get(p + 1);
            last[o + 2] = b.get(p + 2);
            last[o + 3] = b.get(p + 3);
            valid |= 1 << slot;
        } else {
            valid &= ~(1 << slot);
        }
    }

    public static void light(int light, int pname, FloatBuffer b) {
        final int k = pname - 4608;
        final int li = light - 16384;
        if (k < 0 || k > 2 || li < 0 || li > 1) {
            org.lwjgl.opengl.GL11.glLight(light, pname, b);
            return;
        }
        tick();
        send(li * 3 + k, b, false, light, pname);
    }

    public static void model(int pname, FloatBuffer b) {
        if (pname != 2899) {
            org.lwjgl.opengl.GL11.glLightModel(pname, b);
            return;
        }
        tick();
        send(6, b, true, 0, pname);
    }

    public static boolean colorMaterialSame(int face, int mode) {
        return cmValid && cmFace == face && cmMode == mode;
    }

    public static void colorMaterialChanged() {
        cmValid = false;
    }

    public static void colorMaterialSet(int face, int mode) {
        cmFace = face;
        cmMode = mode;
        cmValid = true;
    }
}
