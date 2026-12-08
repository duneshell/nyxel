package dev.apex.misc;

import java.nio.FloatBuffer;

public final class CameraMatrices {
    private CameraMatrices() {}

    private static final float[] projection = new float[16], modelview = new float[16];
    private static int projectionAt = -1, modelviewAt = -1;
    private static boolean haveProjection, haveModelview;

    public static void captured(int pname, FloatBuffer buf) {
        if (buf == null || buf.remaining() < 16) {
            return;
        }
        final int p = buf.position();
        if (pname == 2983) {
            for (int i = 0; i < 16; i++) {
                projection[i] = buf.get(p + i);
            }
            projectionAt = MatrixMirror.ops;
            haveProjection = true;
        } else if (pname == 2982) {
            for (int i = 0; i < 16; i++) {
                modelview[i] = buf.get(p + i);
            }
            modelviewAt = MatrixMirror.ops;
            haveModelview = true;
        }
    }

    private static final FloatBuffer SCRATCH =
            java.nio.ByteBuffer.allocateDirect(64)
                    .order(java.nio.ByteOrder.nativeOrder())
                    .asFloatBuffer();

    public static void read(int pname, FloatBuffer buf) {
        if (buf == null || buf.remaining() < 16 || (pname != 2983 && pname != 2982)) {
            com.mojang.blaze3d.platform.GlStateManager.getFloat(pname, buf);
            return;
        }
        if (pname == 2983) {
            MatrixMirror.projection(SCRATCH);
        } else {
            MatrixMirror.modelview(SCRATCH);
        }
        final int p = buf.position();
        for (int i = 0; i < 16; i++) {
            buf.put(p + i, SCRATCH.get(i));
        }
    }

    private static final SiteMemo VIEWPORT = new SiteMemo("camera viewport", 4);

    public static void viewport(int pname, java.nio.IntBuffer buf) {
        if (pname == 2978 && dev.apex.gl.LazyState.viewport(buf)) {
            return;
        }
        if (pname != 2978 || buf == null || buf.remaining() < 4) {
            org.lwjgl.opengl.GL11.glGetInteger(pname, buf);
            return;
        }
        final int p = buf.position();
        if (VIEWPORT.ask()) {
            org.lwjgl.opengl.GL11.glGetInteger(pname, buf);
            for (int i = 0; i < 4; i++) {
                VIEWPORT.put(i, buf.get(p + i));
            }
            VIEWPORT.done();
            return;
        }
        for (int i = 0; i < 4; i++) {
            buf.put(p + i, VIEWPORT.getInt(i));
        }
    }

    public static boolean supply(int pname, FloatBuffer buf) {
        if (buf == null || buf.remaining() < 16) {
            return false;
        }
        final float[] src;
        if (pname == 2983 && haveProjection && projectionAt == MatrixMirror.ops) {
            src = projection;
        } else if (pname == 2982 && haveModelview && modelviewAt == MatrixMirror.ops) {
            src = modelview;
        } else {
            return false;
        }
        final int p = buf.position();
        for (int i = 0; i < 16; i++) {
            buf.put(p + i, src[i]);
        }
        return true;
    }
}
