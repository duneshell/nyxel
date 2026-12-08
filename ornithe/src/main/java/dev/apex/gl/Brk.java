package dev.apex.gl;

import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;

public final class Brk {
    private Brk() {}

    public static void dispatch(int x, int y, int z) {
        GL43.glDispatchCompute(x, y, z);
    }

    public static void barrier(int bits) {
        GL42.glMemoryBarrier(bits);
    }

    public static void blit(
            int a, int b, int c, int d, int e, int f, int g, int h, int mask, int filter) {
        GL30.glBlitFramebuffer(a, b, c, d, e, f, g, h, mask, filter);
    }

    public static void copyImage(
            int a,
            int b,
            int c,
            int d,
            int e,
            int f,
            int g,
            int h,
            int i,
            int j,
            int k,
            int l,
            int m,
            int n,
            int o) {
        GL43.glCopyImageSubData(a, b, c, d, e, f, g, h, i, j, k, l, m, n, o);
    }

    public static void copyBuffer(int r, int w, long ro, long wo, long size) {
        GL31.glCopyBufferSubData(r, w, ro, wo, size);
    }
}
