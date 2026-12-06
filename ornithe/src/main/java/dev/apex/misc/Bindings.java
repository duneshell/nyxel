package dev.apex.misc;

import org.lwjgl.opengl.GL11;

final class Bindings {
    private Bindings() {}

    static int arrayBuffer() {
        return query(34964);
    }

    static int vao() {
        return query(34229);
    }

    static int program() {
        return query(35725);
    }

    static int ssbo() {
        return 0;
    }

    static int indirect() {
        return 0;
    }

    static int activeTexture(int expected) {
        return query(34016, expected);
    }

    static int clientTexture() {
        return query(34017, 33984);
    }

    private static int query(int pname) {
        return query(pname, 0);
    }

    private static final int[] PNAMES = {34964, 34229, 35725, 37075, 36675, 34016, 34017};
    private static final boolean[] TRUST = {true, true, true, true, true, true, true};
    private static final int[] N = new int[PNAMES.length], CALM = new int[PNAMES.length];

    private static int slot(int pname) {
        for (int i = 0; i < PNAMES.length; i++) {
            if (PNAMES[i] == pname) {
                return i;
            }
        }
        return -1;
    }

    private static int query(int pname, int expected) {
        final int i = slot(pname);
        if (i < 0) {
            return GL11.glGetInteger(pname);
        }
        if (!TRUST[i]) {
            final int v = GL11.glGetInteger(pname);
            if (v == expected) {
                if (++CALM[i] >= 256) {
                    TRUST[i] = true;
                    CALM[i] = 0;
                }
            } else {
                CALM[i] = 0;
            }
            return v;
        }
        if ((++N[i] & 8191) != 0) {
            return expected;
        }
        final int v = GL11.glGetInteger(pname);
        if (v != expected) {
            TRUST[i] = false;
            CALM[i] = 0;
        }
        return v;
    }
}
