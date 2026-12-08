package dev.apex.misc;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

public final class TexCopy {
    private TexCopy() {}

    private static final int TEX2D = 3553,
            ARRAY = 35866,
            READ_FBO = 36008,
            READ_BINDING = 36010,
            COLOR0 = 36064;

    private static int mode;
    private static int fbo;
    private static int imageChecks;

    public static int internalFormat() {
        return GL11.glGetTexLevelParameteri(TEX2D, 0, 4099);
    }

    private static void drain() {
        for (int i = 0; i < 16 && GL11.glGetError() != 0; i++) {}
    }

    public static boolean toLayer(int src, int dstArray, int layer, int w, int h) {
        if (mode == 2) {
            return false;
        }
        try {
            if (mode == 0) {
                final boolean check = imageChecks < 64;
                if (check) {
                    drain();
                }
                dev.apex.gl.Brk.copyImage(
                        src, TEX2D, 0, 0, 0, 0, dstArray, ARRAY, 0, 0, 0, layer, w, h, 1);
                if (!check) {
                    return true;
                }
                imageChecks++;
                if (GL11.glGetError() == 0) {
                    return true;
                }
                mode = 1;
            }
            drain();
            final int prevRead = GL11.glGetInteger(READ_BINDING);
            if (fbo == 0) {
                fbo = GL30.glGenFramebuffers();
            }
            GL30.glBindFramebuffer(READ_FBO, fbo);
            GL30.glFramebufferTexture2D(READ_FBO, COLOR0, TEX2D, src, 0);
            GL11.glBindTexture(ARRAY, dstArray);
            GL12.glCopyTexSubImage3D(ARRAY, 0, 0, 0, layer, 0, 0, w, h);
            GL11.glBindTexture(ARRAY, 0);
            GL30.glFramebufferTexture2D(READ_FBO, COLOR0, TEX2D, 0, 0);
            GL30.glBindFramebuffer(READ_FBO, prevRead);
            if (GL11.glGetError() != 0) {
                mode = 2;
                return false;
            }
            return true;
        } catch (Throwable t) {
            mode = 2;
            return false;
        }
    }

    public static boolean toBound(
            int src, int level, int sx, int sy, int dst, int dx, int dy, int w, int h) {
        if (mode == 2) {
            return false;
        }
        try {
            if (mode == 0) {
                final boolean check = imageChecks < 64;
                if (check) {
                    drain();
                }
                dev.apex.gl.Brk.copyImage(
                        src, TEX2D, level, sx, sy, 0, dst, TEX2D, level, dx, dy, 0, w, h, 1);
                if (!check) {
                    return true;
                }
                imageChecks++;
                if (GL11.glGetError() == 0) {
                    return true;
                }
                mode = 1;
            }
            drain();
            final int prevRead = GL11.glGetInteger(READ_BINDING);
            if (fbo == 0) {
                fbo = GL30.glGenFramebuffers();
            }
            GL30.glBindFramebuffer(READ_FBO, fbo);
            GL30.glFramebufferTexture2D(READ_FBO, COLOR0, TEX2D, src, level);
            GL11.glCopyTexSubImage2D(TEX2D, level, dx, dy, sx, sy, w, h);
            GL30.glFramebufferTexture2D(READ_FBO, COLOR0, TEX2D, 0, 0);
            GL30.glBindFramebuffer(READ_FBO, prevRead);
            if (GL11.glGetError() != 0) {
                mode = 2;
                return false;
            }
            return true;
        } catch (Throwable t) {
            mode = 2;
            return false;
        }
    }
}
