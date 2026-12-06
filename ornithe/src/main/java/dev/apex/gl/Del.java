package dev.apex.gl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

public final class Del {
    private Del() {}

    private static final int FRAMES = 3, BUF = 0, TEX = 1, VAO = 2, FBO = 3, RBO = 4;
    private static int[] kind = new int[256], id = new int[256], at = new int[256];
    private static int n, frame;

    private static boolean later(int k, int i) {
        if (i == 0 || Thread.currentThread() != dev.apex.Apex.clientThread) {
            return false;
        }
        if (n == id.length) {
            kind = java.util.Arrays.copyOf(kind, n * 2);
            id = java.util.Arrays.copyOf(id, n * 2);
            at = java.util.Arrays.copyOf(at, n * 2);
        }
        kind[n] = k;
        id[n] = i;
        at[n] = frame;
        n++;
        return true;
    }

    private static void now(int k, int i) {
        switch (k) {
            case BUF -> GL15.glDeleteBuffers(i);
            case TEX -> GL11.glDeleteTextures(i);
            case VAO -> GL30.glDeleteVertexArrays(i);
            case FBO -> GL30.glDeleteFramebuffers(i);
            default -> GL30.glDeleteRenderbuffers(i);
        }
    }

    public static void frame() {
        frame++;
        int w = 0;
        for (int r = 0; r < n; r++) {
            if (frame - at[r] >= FRAMES) {
                now(kind[r], id[r]);
            } else {
                kind[w] = kind[r];
                id[w] = id[r];
                at[w] = at[r];
                w++;
            }
        }
        n = w;
    }

    private static void ids(int k, java.nio.IntBuffer b) {
        for (int i = b.position(); i < b.limit(); i++) {
            if (!later(k, b.get(i))) {
                now(k, b.get(i));
            }
        }
    }

    public static void buffer(int i) {
        if (!later(BUF, i)) {
            GL15.glDeleteBuffers(i);
        }
    }

    public static void buffer(java.nio.IntBuffer b) {
        ids(BUF, b);
    }

    public static void texture(int i) {
        if (!later(TEX, i)) {
            GL11.glDeleteTextures(i);
        }
    }

    public static void texture(java.nio.IntBuffer b) {
        ids(TEX, b);
    }

    public static void vao(int i) {
        if (!later(VAO, i)) {
            GL30.glDeleteVertexArrays(i);
        }
    }

    public static void fbo(int i) {
        if (!later(FBO, i)) {
            GL30.glDeleteFramebuffers(i);
        }
    }

    public static void fbo(java.nio.IntBuffer b) {
        ids(FBO, b);
    }

    public static void rbo(int i) {
        if (!later(RBO, i)) {
            GL30.glDeleteRenderbuffers(i);
        }
    }
}
