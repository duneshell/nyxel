package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

public final class LabelBatch {
    private LabelBatch() {}

    private static boolean scope;
    private static boolean failed;
    private static final float[] view = new float[16];
    private static final float[] m = new float[16];
    private static final ByteBuffer vb =
            ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static final FloatBuffer vf = vb.asFloatBuffer();

    private static float[] back = new float[3 * 4 * 64];
    private static int backN;

    private static final class Group {
        TextureManager engine;
        Identifier tex;
        float[] d = new float[9 * 4 * 64];
        int n;
    }

    private static final ArrayList<Group> shadow = new ArrayList<>(), main = new ArrayList<>();
    private static int labels;
    private static int cpuLabels;
    private static boolean gpu;
    private static boolean recordOnly;

    private static float[] sLines = new float[7 * 4 * 32], mLines = new float[7 * 4 * 32];
    private static int sLineN, mLineN;

    public static boolean capturing;
    private static ArrayList<Group> target;

    public static boolean enabled() {
        return scope && !failed;
    }

    public static void begin() {
        if (failed) {
            return;
        }
        try {
            MatrixMirror.modelview(vf);
            vf.get(view, 0, 16);
            vf.clear();
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Label batching off (cannot read the matrix): {}", t.toString());
            return;
        }
        reset();
        gpu = LabelGpu.ready();
        if (gpu) {
            LabelGpu.frame();
        }
        scope = true;
    }

    private static void reset() {
        backN = 0;
        labels = 0;
        cpuLabels = 0;
        sLineN = 0;
        mLineN = 0;
        for (Group g : shadow) {
            g.n = 0;
        }
        for (Group g : main) {
            g.n = 0;
        }
        capturing = false;
    }

    public static void end() {
        if (!scope) {
            return;
        }
        scope = false;
        capturing = false;
        if (labels == 0) {
            return;
        }
        try {
            if (gpu) {
                LabelGpu.draw();
            }
            if (cpuLabels > 0) {
                draw();
            } else {
                reset();
            }
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Label batching failed and is switched off: {}", t.toString());
            try {
                GL11.glPopMatrix();
            } catch (Throwable ignored) {
            }
        }
    }

    static void translate(float[] a, float x, float y, float z) {
        a[12] += a[0] * x + a[4] * y + a[8] * z;
        a[13] += a[1] * x + a[5] * y + a[9] * z;
        a[14] += a[2] * x + a[6] * y + a[10] * z;
        a[15] += a[3] * x + a[7] * y + a[11] * z;
    }

    static void scale(float[] a, float x, float y, float z) {
        for (int i = 0; i < 4; i++) {
            a[i] *= x;
            a[4 + i] *= y;
            a[8 + i] *= z;
        }
    }

    static void rotate(float[] a, float angle, int ax, int ay, int az) {
        double rad = Math.toRadians(angle);
        double c = Math.cos(rad), s = Math.sin(rad), t = 1.0 - c;
        double x = ax, y = ay, z = az;
        double r00 = t * x * x + c, r10 = t * x * y + s * z, r20 = t * x * z - s * y;
        double r01 = t * x * y - s * z, r11 = t * y * y + c, r21 = t * y * z + s * x;
        double r02 = t * x * z + s * y, r12 = t * y * z - s * x, r22 = t * z * z + c;
        for (int row = 0; row < 4; row++) {
            double a0 = a[row], a1 = a[4 + row], a2 = a[8 + row];
            a[row] = (float) (a0 * r00 + a1 * r10 + a2 * r20);
            a[4 + row] = (float) (a0 * r01 + a1 * r11 + a2 * r21);
            a[8 + row] = (float) (a0 * r02 + a1 * r12 + a2 * r22);
        }
    }

    static void labelMatrix(
            float[] out, float[] v, float x, float y, float z, float yaw, float pitch, float s) {
        System.arraycopy(v, 0, out, 0, 16);
        translate(out, x, y, z);
        rotate(out, -yaw, 0, 1, 0);
        rotate(out, pitch, 1, 0, 0);
        scale(out, -s, -s, s);
    }

    public static boolean addLabel(
            float x, float y, float z, float yaw, float pitch, float scale, int half, int yOff) {
        if (!enabled() || !dev.apex.font.FontBatch.usable()) {
            return false;
        }
        labelMatrix(m, view, x, y, z, yaw, pitch, scale);
        if (!gpu) {
            backdrop(half, yOff);
        }
        labels++;
        return true;
    }

    private static void backdrop(int half, int yOff) {
        if ((backN + 4) * 3 > back.length) {
            back = java.util.Arrays.copyOf(back, back.length * 2);
        }
        quad(-half - 1, -1 + yOff);
        cpuLabels++;
    }

    private static void quad(int left, int top) {
        final int right = -left;
        final int bottom = top + 9;
        put(left, top);
        put(left, bottom);
        put(right, bottom);
        put(right, top);
    }

    private static void put(float px, float py) {
        back[backN * 3] = m[0] * px + m[4] * py + m[12];
        back[backN * 3 + 1] = m[1] * px + m[5] * py + m[13];
        back[backN * 3 + 2] = m[2] * px + m[6] * py + m[14];
        backN++;
    }

    public static void pass(int which) {
        target = which == 0 ? shadow : main;
        capturing = true;
    }

    public static void passEnd() {
        capturing = false;
    }

    public static void captureRects(float[] rc, int count) {
        if (recTarget != null) {
            record(null, null, rc, count, true);
            if (recordOnly) {
                return;
            }
        }
        final boolean sh = target == shadow;
        float[] arr = sh ? sLines : mLines;
        int nn = sh ? sLineN : mLineN;
        final int need = (nn + (count / 8) * 4) * 7;
        if (need > arr.length) {
            arr = java.util.Arrays.copyOf(arr, Math.max(need, arr.length * 2));
        }
        for (int o = 0; o < count; o += 8) {
            for (int k = 0; k < 4; k++) {
                final float px = k == 0 || k == 3 ? rc[o] : rc[o + 2];
                final float py = k < 2 ? rc[o + 1] : rc[o + 3];
                final int w = nn * 7;
                arr[w] = m[0] * px + m[4] * py + m[12];
                arr[w + 1] = m[1] * px + m[5] * py + m[13];
                arr[w + 2] = m[2] * px + m[6] * py + m[14];
                arr[w + 3] = rc[o + 4];
                arr[w + 4] = rc[o + 5];
                arr[w + 5] = rc[o + 6];
                arr[w + 6] = rc[o + 7];
                nn++;
            }
        }
        if (sh) {
            sLines = arr;
            sLineN = nn;
        } else {
            mLines = arr;
            mLineN = nn;
        }
    }

    private static void drawLines(float[] arr, int count) {
        if (count == 0) {
            return;
        }
        final ByteBuffer b = buffer(count * 16);
        Par.range(
                count,
                Par.MIN,
                new Fork.Part() {
                    @Override
                    public void run(int part, int from, int to) {
                        for (int i = from, w = from * 16; i < to; i++, w += 16) {
                            final int o = i * 7;
                            b.putFloat(w, arr[o]);
                            b.putFloat(w + 4, arr[o + 1]);
                            b.putFloat(w + 8, arr[o + 2]);
                            b.put(w + 12, (byte) c255(arr[o + 3]));
                            b.put(w + 13, (byte) c255(arr[o + 4]));
                            b.put(w + 14, (byte) c255(arr[o + 5]));
                            b.put(w + 15, (byte) c255(arr[o + 6]));
                        }
                    }
                });
        b.clear();
        GlStateManager.disableTexture();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        try {
            b.position(0);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 16, b);
            b.position(12);
            GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 16, b);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
        } finally {
            b.clear();
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            GlStateManager.enableTexture();
        }
    }

    static final class Seg {
        TextureManager engine;
        Identifier tex;
        float[] buf;
        int count;
        boolean rects;
    }

    static final class Mesh {
        final ArrayList<Seg> p0 = new ArrayList<>(), p1 = new ArrayList<>();
    }

    private static final java.util.HashMap<String, Mesh> meshes = new java.util.HashMap<>();
    private static ArrayList<Seg> recTarget;

    public static void resetMeshes() {
        LabelGpu.invalidate();
        meshes.clear();
    }

    public static void labelText(
            net.minecraft.client.render.TextRenderer font, String text, int half, int yOff) {
        if (gpu) {
            if (gpuLabel(font, text, half, yOff)) {
                return;
            }
            backdrop(half, yOff);
        }
        final Mesh hit = meshes.get(text);
        if (hit != null) {
            pass(0);
            replay(hit.p0);
            pass(1);
            replay(hit.p1);
            passEnd();
            return;
        }
        final Mesh rec = new Mesh();
        try {
            pass(0);
            recTarget = rec.p0;
            font.draw(text, -half, yOff, 553648127);
            pass(1);
            recTarget = rec.p1;
            font.draw(text, -half, yOff, -1);
        } finally {
            recTarget = null;
            passEnd();
        }
        if (!rec.p1.isEmpty()) {
            if (meshes.size() >= 3072) {
                meshes.clear();
            }
            meshes.put(text, rec);
        }
    }

    private static int buildFrame, buildsLeft;

    private static boolean gpuLabel(
            net.minecraft.client.render.TextRenderer font, String text, int half, int yOff) {
        final String key = yOff == 0 ? text : text + '\u0000' + yOff;
        LabelGpu.Gm g = LabelGpu.get(key);
        if (g == null) {
            final int f = PlayerLod.frame();
            if (f != buildFrame) {
                buildFrame = f;
                buildsLeft = Cadence.budget(8);
            }
            if (buildsLeft <= 0) {
                return true;
            }
            buildsLeft--;
            final Mesh rec = new Mesh();
            recordOnly = true;
            try {
                pass(0);
                recTarget = rec.p0;
                font.draw(text, -half, yOff, 553648127);
                pass(1);
                recTarget = rec.p1;
                font.draw(text, -half, yOff, -1);
            } finally {
                recTarget = null;
                recordOnly = false;
                passEnd();
            }
            g = LabelGpu.build(rec, half, yOff);
            if (g == null) {
                return false;
            }
            LabelGpu.put(key, g);
        }
        LabelGpu.queue(g, m);
        return true;
    }

    private static void replay(ArrayList<Seg> segs) {
        for (int i = 0; i < segs.size(); i++) {
            final Seg s = segs.get(i);
            if (s.rects) {
                captureRects(s.buf, s.count);
            } else {
                capture(s.engine, s.tex, s.buf, s.count);
            }
        }
    }

    private static void record(
            TextureManager engine, Identifier tex, float[] buf, int count, boolean rects) {
        final Seg s = new Seg();
        s.engine = engine;
        s.tex = tex;
        s.buf = java.util.Arrays.copyOf(buf, count);
        s.count = count;
        s.rects = rects;
        recTarget.add(s);
    }

    public static void capture(TextureManager engine, Identifier tex, float[] buf, int count) {
        if (recTarget != null) {
            record(engine, tex, buf, count, false);
            if (recordOnly) {
                return;
            }
        }
        Group g = null;
        ArrayList<Group> list = target;
        for (int i = 0; i < list.size(); i++) {
            Group c = list.get(i);
            if (c.tex == tex || (c.tex != null && c.tex.equals(tex))) {
                g = c;
                break;
            }
        }
        if (g == null) {
            g = new Group();
            g.tex = tex;
            g.engine = engine;
            list.add(g);
        }
        final int verts = count / 8;
        if ((g.n + verts) * 9 > g.d.length) {
            g.d = java.util.Arrays.copyOf(g.d, Math.max(g.d.length * 2, (g.n + verts) * 9));
        }
        final float[] d = g.d;
        int w = g.n * 9;
        for (int o = 0; o < count; o += 8) {
            final float px = buf[o], py = buf[o + 1];
            d[w] = m[0] * px + m[4] * py + m[12];
            d[w + 1] = m[1] * px + m[5] * py + m[13];
            d[w + 2] = m[2] * px + m[6] * py + m[14];
            d[w + 3] = buf[o + 2];
            d[w + 4] = buf[o + 3];
            d[w + 5] = buf[o + 4];
            d[w + 6] = buf[o + 5];
            d[w + 7] = buf[o + 6];
            d[w + 8] = buf[o + 7];
            w += 9;
        }
        g.n += verts;
    }

    private static ByteBuffer db =
            ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());

    private static ByteBuffer buffer(int bytes) {
        if (db.capacity() < bytes) {
            db =
                    ByteBuffer.allocateDirect(Math.max(bytes, db.capacity() * 2))
                            .order(ByteOrder.nativeOrder());
        }
        db.clear();
        return db;
    }

    private static void draw() {
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        GlStateManager.disableDepthTest();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);

        if (backN > 0) {
            GlStateManager.disableTexture();
            GlStateManager.color4f(0.0F, 0.0F, 0.0F, 0.25F);
            final ByteBuffer b = buffer(backN * 12);
            for (int i = 0; i < backN * 3; i++) {
                b.putFloat(i * 4, back[i]);
            }
            b.clear();
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            try {
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 12, b);
                GL11.glDrawArrays(GL11.GL_QUADS, 0, backN);
            } finally {
                GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            }
            GlStateManager.enableTexture();
        }
        drawText(shadow);
        drawLines(sLines, sLineN);
        GlStateManager.enableDepthTest();
        GlStateManager.depthMask(true);
        drawText(main);
        drawLines(mLines, mLineN);

        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glPopMatrix();
        reset();
    }

    private static int c255(float v) {
        int i = (int) (v * 255.0F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static void drawText(ArrayList<Group> groups) {
        for (int gi = 0; gi < groups.size(); gi++) {
            final Group g = groups.get(gi);
            if (g.n == 0) {
                continue;
            }
            final ByteBuffer b = buffer(g.n * 24);
            final float[] d = g.d;
            Par.range(
                    g.n,
                    Par.MIN,
                    new Fork.Part() {
                        @Override
                        public void run(int part, int from, int to) {
                            for (int i = from, w = from * 24; i < to; i++, w += 24) {
                                final int o = i * 9;
                                b.putFloat(w, d[o]);
                                b.putFloat(w + 4, d[o + 1]);
                                b.putFloat(w + 8, d[o + 2]);
                                b.putFloat(w + 12, d[o + 3]);
                                b.putFloat(w + 16, d[o + 4]);
                                b.put(w + 20, (byte) c255(d[o + 5]));
                                b.put(w + 21, (byte) c255(d[o + 6]));
                                b.put(w + 22, (byte) c255(d[o + 7]));
                                b.put(w + 23, (byte) c255(d[o + 8]));
                            }
                        }
                    });
            b.clear();
            g.engine.bind(g.tex);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
            try {
                b.position(0);
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 24, b);
                b.position(12);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 24, b);
                b.position(20);
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 24, b);
                GL11.glDrawArrays(GL11.GL_QUADS, 0, g.n);
            } finally {
                b.clear();
                GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
                GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
                GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            }
        }
    }
}
