package dev.apex.font;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.Apex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

public final class FontBatch {
    private FontBatch() {}

    public static float r = 1, g = 1, b = 1, a = 1;

    public static boolean active;
    private static int outer;
    private static boolean disabled;

    private static final int QUAD = 8 * 4;
    private static final float[] buf = new float[1024 * QUAD];
    private static int n;
    private static TextureManager engine;
    private static Identifier tex;

    private static final int NB = 16;
    private static final Identifier[] bTex = new Identifier[NB];
    private static final int[] bLayer = new int[NB], bN = new int[NB];
    private static final float[][] bBuf = new float[NB][];
    private static int nb, bLast = -1;
    public static int layer = 1;

    private static final int DSTRIDE = 20;
    private static final ByteBuffer dbuf =
            ByteBuffer.allocateDirect(1024 * 4 * DSTRIDE).order(ByteOrder.nativeOrder());
    private static boolean directFailed;

    public static boolean rec;
    private static float[] recData = new float[12 * 64];
    private static Identifier[] recTex = new Identifier[64];
    private static int recN;
    private static float recOx, recOy;

    public static void recStart(float ox, float oy) {
        rec = true;
        recN = 0;
        recOx = ox;
        recOy = oy;
    }

    public static GlyphCache.Run recStop() {
        rec = false;
        if (recN == 0) {
            return null;
        }
        float[] d = new float[recN * 12];
        System.arraycopy(recData, 0, d, 0, d.length);
        Identifier[] t = new Identifier[recN];
        System.arraycopy(recTex, 0, t, 0, recN);
        return new GlyphCache.Run(d, t, recN);
    }

    public static boolean usable() {
        return !disabled;
    }

    private static boolean hold;

    public static void holdBegin() {
        if (!usable()) {
            return;
        }
        if (active) {
            flush();
        }
        hold = true;
        active = true;
        n = 0;
        rectN = 0;
    }

    public static void holdEnd() {
        if (!hold) {
            return;
        }
        hold = false;
        end();
    }

    public static void begin() {
        if (hold && active) {
            return;
        }
        if (active) {
            flush();
        }
        active = true;
        n = 0;
    }

    public static void enter() {
        if (!usable()) {
            return;
        }
        if (outer == 0 && !(hold && active)) {
            if (active) {
                flush();
            }
            active = true;
            n = 0;
        }
        outer++;
    }

    public static void leave() {
        if (outer == 0) {
            return;
        }
        if (--outer == 0 && !hold) {
            end();
        }
    }

    public static boolean inOuter() {
        return outer > 0;
    }

    public static void end() {
        if (!active || hold) {
            return;
        }
        try {
            flush();
        } finally {
            active = false;
        }
    }

    public static void flushPending() {
        if (active) {
            flush();
        }
    }

    public static void add(
            TextureManager e,
            Identifier t,
            float x,
            float y,
            float skew,
            float width,
            float u0,
            float v0,
            float u1,
            float v1) {
        if (engine != e) {
            flush();
            engine = e;
        }
        int k = bLast;
        final int ly = layer;
        if (k < 0 || bTex[k] != t || bLayer[k] != ly) {
            k = -1;
            for (int i = 0; i < nb; i++) {
                if (bTex[i] == t && bLayer[i] == ly) {
                    k = i;
                    break;
                }
            }
            if (k < 0) {
                if (nb == NB) {
                    flush();
                }
                k = nb++;
                bTex[k] = t;
                bLayer[k] = ly;
                bN[k] = 0;
                if (bBuf[k] == null) {
                    bBuf[k] = new float[256 * QUAD];
                }
            }
            bLast = k;
        }
        if (bN[k] + QUAD > bBuf[k].length) {
            if (bBuf[k].length >= buf.length) {
                flush();
                k = nb++;
                bTex[k] = t;
                bLayer[k] = ly;
                bN[k] = 0;
                bLast = k;
            } else {
                bBuf[k] =
                        java.util.Arrays.copyOf(bBuf[k], Math.min(buf.length, bBuf[k].length * 2));
            }
        }
        tex = t;
        final float h = 7.99F;
        final float cr = r, cg = g, cb = b, ca = a;
        if (rec) {
            if (recN * 12 + 12 > recData.length) {
                if (recN >= 2048) {
                    rec = false;
                } else {
                    recData = java.util.Arrays.copyOf(recData, recData.length * 2);
                    recTex = java.util.Arrays.copyOf(recTex, recTex.length * 2);
                }
            }
            if (rec) {
                int o = recN * 12;
                recData[o] = x - recOx;
                recData[o + 1] = y - recOy;
                recData[o + 2] = skew;
                recData[o + 3] = width;
                recData[o + 4] = u0;
                recData[o + 5] = v0;
                recData[o + 6] = u1;
                recData[o + 7] = v1;
                recData[o + 8] = cr;
                recData[o + 9] = cg;
                recData[o + 10] = cb;
                recData[o + 11] = ca;
                recTex[recN++] = t;
            }
        }
        final float[] q = bBuf[k];
        int o = bN[k];
        o = put(q, o, x + skew, y, u0, v0, cr, cg, cb, ca);
        o = put(q, o, x - skew, y + h, u0, v1, cr, cg, cb, ca);
        o = put(q, o, x + width - skew, y + h, u1, v1, cr, cg, cb, ca);
        o = put(q, o, x + width + skew, y, u1, v0, cr, cg, cb, ca);
        bN[k] = o;
    }

    private static int put(
            float[] q,
            int o,
            float x,
            float y,
            float u,
            float v,
            float cr,
            float cg,
            float cb,
            float ca) {
        q[o] = x;
        q[o + 1] = y;
        q[o + 2] = u;
        q[o + 3] = v;
        q[o + 4] = cr;
        q[o + 5] = cg;
        q[o + 6] = cb;
        q[o + 7] = ca;
        return o + 8;
    }

    private static int clamp255(float v) {
        int i = (int) (v * 255.0F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static void drawDirect(int count) {
        final ByteBuffer b = dbuf;
        int w = 0;
        int pr = -1, pg = -1, pb = -1, pa = -1;
        byte br = 0, bg = 0, bb = 0, ba = 0;
        for (int o = 0; o < count; o += 8) {
            final float fr = buf[o + 4], fg = buf[o + 5], fb = buf[o + 6], fa = buf[o + 7];
            if (Float.floatToRawIntBits(fr) != pr
                    || Float.floatToRawIntBits(fg) != pg
                    || Float.floatToRawIntBits(fb) != pb
                    || Float.floatToRawIntBits(fa) != pa) {
                pr = Float.floatToRawIntBits(fr);
                pg = Float.floatToRawIntBits(fg);
                pb = Float.floatToRawIntBits(fb);
                pa = Float.floatToRawIntBits(fa);
                br = (byte) clamp255(fr);
                bg = (byte) clamp255(fg);
                bb = (byte) clamp255(fb);
                ba = (byte) clamp255(fa);
            }
            b.putFloat(w, buf[o]);
            b.putFloat(w + 4, buf[o + 1]);
            b.putFloat(w + 8, buf[o + 2]);
            b.putFloat(w + 12, buf[o + 3]);
            b.put(w + 16, br);
            b.put(w + 17, bg);
            b.put(w + 18, bb);
            b.put(w + 19, ba);
            w += DSTRIDE;
        }
        if (recording != null && !recording.invalid) {
            recording.add(engine, tex, b, count / 8);
        }
        drawBuffer(b, count / 8);
    }

    private static void drawBuffer(ByteBuffer b, int vertices) {
        b.clear();
        if (dev.apex.misc.GuiEngine.active() && dev.apex.misc.GuiEngine.bytes(b, vertices)) {
            b.clear();
            return;
        }
        final int first =
                dev.apex.misc.ImmediateVao.begin(
                        dev.apex.misc.ImmediateVao.FONT, b, vertices, DSTRIDE);
        if (first >= 0) {
            try {
                GL11.glDrawArrays(GL11.GL_QUADS, first, vertices);
            } finally {
                dev.apex.misc.ImmediateVao.end();
                b.clear();
            }
            return;
        }
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        final int vbo = dev.apex.misc.StreamVbo.begin(b, vertices * DSTRIDE);
        try {
            if (vbo >= 0) {
                GL11.glVertexPointer(2, GL11.GL_FLOAT, DSTRIDE, (long) vbo);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, DSTRIDE, (long) vbo + 8);
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, DSTRIDE, (long) vbo + 16);
            } else {
                b.position(0);
                GL11.glVertexPointer(2, GL11.GL_FLOAT, DSTRIDE, b);
                b.position(8);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, DSTRIDE, b);
                b.position(16);
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, DSTRIDE, b);
            }
            GL11.glDrawArrays(GL11.GL_QUADS, 0, vertices);
        } finally {
            if (vbo >= 0) {
                dev.apex.misc.StreamVbo.end();
            }
            b.clear();
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        }
    }

    public static int generation;

    public static final class Mesh {
        Identifier[] tex = new Identifier[4];
        int[] vertices = new int[4];
        byte[][] data = new byte[4][];
        final int[] gl = new int[16];
        int replays;

        Mesh() {
            final int[] ids = gl;
            CLEANER.register(this, () -> dev.apex.misc.GuiEngine.release(ids));
        }

        float[][] xyuv = new float[4][];
        int[][] rgba = new int[4][];
        int runs;
        TextureManager engine;
        boolean invalid;
        public float endR, endG, endB, endA;

        void add(TextureManager e, Identifier t, ByteBuffer b, int verts) {
            if (runs == tex.length) {
                tex = java.util.Arrays.copyOf(tex, runs * 2);
                vertices = java.util.Arrays.copyOf(vertices, runs * 2);
                data = java.util.Arrays.copyOf(data, runs * 2);
                xyuv = java.util.Arrays.copyOf(xyuv, runs * 2);
                rgba = java.util.Arrays.copyOf(rgba, runs * 2);
            }
            final byte[] copy = new byte[verts * DSTRIDE];
            final ByteBuffer d = b.duplicate();
            d.clear();
            d.get(copy, 0, copy.length);
            engine = e;
            tex[runs] = t;
            vertices[runs] = verts;
            data[runs++] = copy;
        }

        void decode(int i) {
            if (xyuv[i] != null) {
                return;
            }
            final int n = vertices[i];
            final ByteBuffer src = ByteBuffer.wrap(data[i]).order(ByteOrder.nativeOrder());
            final float[] f = new float[n * 4];
            final int[] c = new int[n];
            for (int v = 0; v < n; v++) {
                final int p = v * DSTRIDE;
                f[v * 4] = src.getFloat(p);
                f[v * 4 + 1] = src.getFloat(p + 4);
                f[v * 4 + 2] = src.getFloat(p + 8);
                f[v * 4 + 3] = src.getFloat(p + 12);
                c[v] = src.getInt(p + 16);
            }
            rgba[i] = c;
            xyuv[i] = f;
        }
    }

    private static final java.lang.ref.Cleaner CLEANER = java.lang.ref.Cleaner.create();

    private static Mesh recording;

    public static void startRecording() {
        recording = new Mesh();
    }

    public static Mesh stopRecording() {
        final Mesh m = recording;
        recording = null;
        if (m == null || m.invalid) {
            return null;
        }
        m.endR = r;
        m.endG = g;
        m.endB = b;
        m.endA = a;
        return m;
    }

    public static boolean canReplay(Mesh m) {
        if (disabled || m == null || m.invalid || m.runs == 0) {
            return false;
        }
        for (int i = 0; i < m.runs; i++) {
            if (m.data[i].length > dbuf.capacity()) {
                return false;
            }
        }
        return true;
    }

    public static boolean replay(Mesh m) {
        if (disabled || m == null || m.invalid) {
            return false;
        }
        try {
            for (int i = 0; i < m.runs; i++) {
                m.engine.bind(m.tex[i]);
                if (dev.apex.misc.GuiEngine.active()) {
                    m.decode(i);
                    final int vc = m.vertices[i];
                    if ((vc >= 32) && i < m.gl.length && m.replays >= 1) {
                        if (m.gl[i] == 0) {
                            m.gl[i] = dev.apex.misc.GuiEngine.upload(m.xyuv[i], m.rgba[i], vc);
                        }
                        if (m.gl[i] != 0 && dev.apex.misc.GuiEngine.retainedRun(m.gl[i], vc)) {
                            continue;
                        }
                    }
                    if (dev.apex.misc.GuiEngine.meshRun(m.xyuv[i], m.rgba[i], vc)) {
                        continue;
                    }
                }
                final ByteBuffer d = dbuf;
                d.clear();
                final byte[] src = m.data[i];
                if (d.capacity() < src.length) {
                    return false;
                }
                d.put(src, 0, src.length);
                drawBuffer(d, m.vertices[i]);
            }
        } catch (Throwable t) {
            return false;
        }
        m.replays++;
        r = m.endR;
        g = m.endG;
        b = m.endB;
        a = m.endA;
        GlStateManager.color4f(m.endR, m.endG, m.endB, m.endA);
        return true;
    }

    private static final float[] rects = new float[256 * 8];
    private static int rectN;
    private static final ByteBuffer rbuf =
            ByteBuffer.allocateDirect(256 * 4 * 12).order(ByteOrder.nativeOrder());

    public static void addRect(float x0, float yBottom, float x1, float yTop) {
        if (rectN + 8 > rects.length) {
            flush();
        }
        final int o = rectN;
        rects[o] = x0;
        rects[o + 1] = yBottom;
        rects[o + 2] = x1;
        rects[o + 3] = yTop;
        rects[o + 4] = r;
        rects[o + 5] = g;
        rects[o + 6] = b;
        rects[o + 7] = a;
        rectN += 8;
    }

    private static void flushRects() {
        final int count = rectN;
        rectN = 0;
        if (recording != null) {
            recording.invalid = true;
        }
        if (dev.apex.misc.LabelBatch.capturing) {
            dev.apex.misc.LabelBatch.captureRects(rects, count);
            return;
        }
        if (dev.apex.misc.GuiEngine.active() && dev.apex.misc.GuiEngine.rects(rects, count)) {
            return;
        }
        final float cr = r, cg = g, cb = b, ca = a;
        final ByteBuffer v = rbuf;
        int w = 0;
        for (int o = 0; o < count; o += 8) {
            final byte br = (byte) clamp255(rects[o + 4]), bg = (byte) clamp255(rects[o + 5]);
            final byte bb = (byte) clamp255(rects[o + 6]), ba = (byte) clamp255(rects[o + 7]);
            for (int k = 0; k < 4; k++) {
                v.putFloat(w, (k == 0 || k == 3) ? rects[o] : rects[o + 2]);
                v.putFloat(w + 4, (k < 2) ? rects[o + 1] : rects[o + 3]);
                v.put(w + 8, br);
                v.put(w + 9, bg);
                v.put(w + 10, bb);
                v.put(w + 11, ba);
                w += 12;
            }
        }
        GlStateManager.disableTexture();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        try {
            v.position(0);
            GL11.glVertexPointer(2, GL11.GL_FLOAT, 12, v);
            v.position(8);
            GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 12, v);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, count / 2);
        } finally {
            v.clear();
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            GlStateManager.enableTexture();
            GlStateManager.color4f(cr, cg, cb, ca);
        }
    }

    private static void flush() {
        if (nb != 0) {
            final Identifier keep = tex;
            final int count = nb;
            nb = 0;
            bLast = -1;
            for (int ly = 0; ly <= 1; ly++) {
                for (int k = 0; k < count; k++) {
                    if (bLayer[k] != ly || bN[k] == 0) {
                        continue;
                    }
                    System.arraycopy(bBuf[k], 0, buf, 0, bN[k]);
                    n = bN[k];
                    tex = bTex[k];
                    bN[k] = 0;
                    flushGlyphs();
                }
            }
            n = 0;
            tex = keep;
        }
        if (rectN != 0) {
            try {
                flushRects();
            } catch (Throwable t) {
                disabled = true;
                active = false;
                hold = false;
                outer = 0;
                rectN = 0;
                Apex.LOG.error("Fast font disabled after an error", t);
            }
        }
    }

    private static void flushGlyphs() {
        if (n == 0) {
            return;
        }
        final int count = n;
        n = 0;
        if (dev.apex.misc.LabelBatch.capturing) {
            if (recording != null) {
                recording.invalid = true;
            }
            dev.apex.misc.LabelBatch.capture(engine, tex, buf, count);
            return;
        }
        final float cr = r, cg = g, cb = b, ca = a;
        try {
            engine.bind(tex);
            if (!directFailed) {
                try {
                    drawDirect(count);
                    GlStateManager.color4f(cr, cg, cb, ca);
                    return;
                } catch (Throwable direct) {
                    if (recording != null) {
                        recording.invalid = true;
                    }
                    directFailed = true;
                    Apex.LOG.warn(
                            "Direct text drawing disabled, using the tessellator: {}",
                            direct.toString());
                }
            }
            if (recording != null) {
                recording.invalid = true;
            }
            Tessellator t = Tessellator.getInstance();
            BufferBuilder wr = t.getBuilder();
            boolean started;
            try {
                wr.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
                started = true;
            } catch (IllegalStateException busy) {
                started = false;
            }
            if (started) {
                int pr = -1, pg = -1, pb = -1, pa = -1;
                int ir = 0, ig = 0, ib = 0, ia = 0;
                for (int o = 0; o < count; o += 8) {
                    final float fr = buf[o + 4], fg = buf[o + 5], fb = buf[o + 6], fa = buf[o + 7];
                    if (Float.floatToRawIntBits(fr) != pr
                            || Float.floatToRawIntBits(fg) != pg
                            || Float.floatToRawIntBits(fb) != pb
                            || Float.floatToRawIntBits(fa) != pa) {
                        pr = Float.floatToRawIntBits(fr);
                        pg = Float.floatToRawIntBits(fg);
                        pb = Float.floatToRawIntBits(fb);
                        pa = Float.floatToRawIntBits(fa);
                        ir = clamp255(fr);
                        ig = clamp255(fg);
                        ib = clamp255(fb);
                        ia = clamp255(fa);
                    }
                    wr.vertex(buf[o], buf[o + 1], 0.0D)
                            .texture(buf[o + 2], buf[o + 3])
                            .color(ir, ig, ib, ia)
                            .nextVertex();
                }
                t.end();
                GlStateManager.color4f(cr, cg, cb, ca);
            } else {
                GL11.glBegin(GL11.GL_QUADS);
                for (int o = 0; o < count; o += 8) {
                    GL11.glColor4f(buf[o + 4], buf[o + 5], buf[o + 6], buf[o + 7]);
                    GL11.glTexCoord2f(buf[o + 2], buf[o + 3]);
                    GL11.glVertex3f(buf[o], buf[o + 1], 0.0F);
                }
                GL11.glEnd();
                GlStateManager.color4f(cr, cg, cb, ca);
            }
        } catch (Throwable ex) {
            disabled = true;
            active = false;
            hold = false;
            outer = 0;
            Apex.LOG.error("Fast font disabled after an error", ex);
        }
    }
}
