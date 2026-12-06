package dev.apex.misc;

public final class TexParams {
    private TexParams() {}

    private static final int[] ID = new int[16], PN = new int[16], VAL = new int[16];
    private static int n;

    public static void forget() {
        n = 0;
    }

    public static void set(int bound, int target, int pname, int value) {
        for (int i = 0; i < n; i++) {
            if (ID[i] == bound && PN[i] == pname) {
                if (VAL[i] != value) {
                    VAL[i] = value;
                    org.lwjgl.opengl.GL11.glTexParameteri(target, pname, value);
                }
                return;
            }
        }
        org.lwjgl.opengl.GL11.glTexParameteri(target, pname, value);
        if (n < ID.length) {
            ID[n] = bound;
            PN[n] = pname;
            VAL[n++] = value;
        }
    }
}
