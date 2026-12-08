package dev.apex.misc;

import dev.apex.Apex;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

public final class AnimGpu {
    private AnimGpu() {}

    private static int boundUses;
    private static boolean boundBroken;

    private static int boundNow() {
        if (boundBroken || LegionState.unit != 0 || LegionState.tex0 <= 0) {
            return GL11.glGetInteger(BINDING);
        }
        if ((++boundUses & 255) == 1) {
            final int real = GL11.glGetInteger(BINDING);
            if (real != LegionState.tex0) {
                boundBroken = true;
            }
            return real;
        }
        return LegionState.tex0;
    }

    private static final int TEX2D = 3553,
            BINDING = 32873,
            RGBA8 = 32856,
            BGRA = 32993,
            REV = 33639;
    private static final int AHEAD = 2;
    private static final long MAX_BYTES = 1152L * 1024 * 1024;

    private static boolean tried, available, disabled;
    private static long residentBytes;
    private static IntBuffer buf = BufferUtils.createIntBuffer(1 << 16);

    public static final class Entry {
        int tex;
        int frames;
        int levels;
        int w, h;
        boolean[] resident;
        IdentityHashMap<int[][], Integer> index;
        boolean broken;
        long bytes;
    }

    public static boolean available() {
        if (disabled) {
            return false;
        }
        if (!tried) {
            tried = true;
            try {
                available = org.lwjgl.opengl.GLContext.getCapabilities().OpenGL43;
            } catch (Throwable t) {
                available = false;
            }
        }
        return available;
    }

    public static Entry create() {
        return new Entry();
    }

    public static boolean frame(
            Entry e, List<int[][]> frames, int[][] data, int w, int h, int x, int y) {
        if (e.broken || disabled) {
            return false;
        }
        try {
            if (e.tex == 0 && !allocate(e, frames, w, h)) {
                e.broken = true;
                return false;
            }
            final Integer k = e.index.get(data);
            if (k == null || w != e.w || h != e.h) {
                return false;
            }
            final int prevTex = boundNow();
            boolean uploadedAny = false;
            if (!e.resident[k]) {
                uploadFrame(e, k, data);
                uploadedAny = true;
            }
            for (int a = 1; a <= AHEAD; a++) {
                final int n = (k + a) % e.frames;
                if (!e.resident[n]) {
                    uploadFrame(e, n, frames.get(n));
                    uploadedAny = true;
                }
            }
            if (uploadedAny) {
                GL11.glBindTexture(TEX2D, prevTex);
            }
            final int levels = Math.min(e.levels, data.length);
            for (int l = 0; l < levels; l++) {
                final int lh = h >> l;
                if (!TexCopy.toBound(e.tex, l, 0, k * lh, prevTex, x >> l, y >> l, w >> l, lh)) {
                    Apex.LOG.warn(
                            "Animated textures on the GPU switched off (the driver refused both copy paths)");
                    disabled = true;
                    release(e);
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            Apex.LOG.warn("Animated textures on the GPU switched off", t);
            disabled = true;
            e.broken = true;
            return false;
        }
    }

    private static boolean allocate(Entry e, List<int[][]> frames, int w, int h) {
        final int n = frames.size();
        if (n < 2 || w <= 0 || h <= 0) {
            return false;
        }
        final int levels = frames.get(0).length;
        long bytes = 0L;
        for (int l = 0; l < levels; l++) {
            bytes += (long) (w >> l) * (h >> l) * n * 4L;
        }
        if (residentBytes + bytes > MAX_BYTES) {
            return false;
        }
        for (int[][] f : frames) {
            if (f.length != levels) {
                return false;
            }
            for (int l = 0; l < levels; l++) {
                if (f[l] == null || f[l].length != (w >> l) * (h >> l)) {
                    return false;
                }
            }
        }
        final int prev = GL11.glGetInteger(BINDING);
        final int atlasFmt = TexCopy.internalFormat();
        final int fmt = (atlasFmt == 6408 || atlasFmt == 4) ? 6408 : RGBA8;
        e.tex = GL11.glGenTextures();
        GL11.glBindTexture(TEX2D, e.tex);
        for (int l = 0; l < levels; l++) {
            GL11.glTexImage2D(TEX2D, l, fmt, w >> l, (h >> l) * n, 0, BGRA, REV, (ByteBuffer) null);
        }
        GL11.glTexParameteri(TEX2D, 10241, 9728);
        GL11.glTexParameteri(TEX2D, 10240, 9728);
        GL11.glTexParameteri(TEX2D, 33084, 0);
        GL11.glTexParameteri(TEX2D, 33085, levels - 1);
        GL11.glBindTexture(TEX2D, prev);
        e.frames = n;
        e.levels = levels;
        e.w = w;
        e.h = h;
        e.resident = new boolean[n];
        e.index = new IdentityHashMap<>();
        for (int i = 0; i < n; i++) {
            e.index.put(frames.get(i), i);
        }
        e.bytes = bytes;
        residentBytes += bytes;
        return true;
    }

    private static void uploadFrame(Entry e, int k, int[][] data) {
        GL11.glBindTexture(TEX2D, e.tex);
        GL11.glPixelStorei(3314, 0);
        GL11.glPixelStorei(3315, 0);
        GL11.glPixelStorei(3316, 0);
        GL11.glPixelStorei(3317, 4);
        for (int l = 0; l < e.levels; l++) {
            final int[] px = data[l];
            if (buf.capacity() < px.length) {
                buf = BufferUtils.createIntBuffer(Math.max(px.length, buf.capacity() * 2));
            }
            buf.clear();
            buf.put(px, 0, px.length);
            buf.flip();
            final int lh = e.h >> l;
            GL11.glTexSubImage2D(TEX2D, l, 0, k * lh, e.w >> l, lh, BGRA, REV, buf);
        }
        e.resident[k] = true;
    }

    public static void release(Entry e) {
        if (e == null) {
            return;
        }
        if (e.tex != 0) {
            try {
                dev.apex.gl.Del.texture(e.tex);
            } catch (Throwable ignored) {
            }
            residentBytes = Math.max(0L, residentBytes - e.bytes);
            e.tex = 0;
        }
        e.index = null;
        e.resident = null;
        e.broken = false;
    }
}
