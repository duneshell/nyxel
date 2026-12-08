package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL43;

final class LabelGpu {
    private LabelGpu() {}

    static final class GSeg {
        TextureManager engine;
        Identifier tex;
        int first, count;
        boolean rects;
    }

    static final class Gm {
        int back;
        final ArrayList<GSeg> p0 = new ArrayList<>(), p1 = new ArrayList<>();
    }

    private static final int CAP = 6 << 20;
    private static final int VSIZE = 20;
    private static final int ISIZE = 36;
    private static final int ARRAY = 34962, INDIRECT = 36671, STATIC = 35048, STREAM = 35040;
    private static boolean tried, ok, checked;
    private static int prog, vao, meshVbo, instVbo, cmdVbo, uMode, uFog, mode = -1;
    private static final PersistRing RING = new PersistRing(8L << 20);
    private static boolean instRing;
    private static ByteBuffer stage, ib, cmd;
    private static long instCap, cmdOff;
    private static boolean cmdInit;
    private static final long CMD_CAP = 1L << 20;
    private static int cur, uploaded, cmdN;
    private static boolean resetPending;
    private static final HashMap<String, Gm> map = new HashMap<>();
    private static Gm[] gms = new Gm[64];
    private static int gn;

    private static final String VS =
            "#version 330 compatibility\n"
                    + "layout(location=0) in vec2 aPos;\n"
                    + "layout(location=1) in vec3 aM0;\n"
                    + "layout(location=2) in vec3 aM1;\n"
                    + "layout(location=3) in vec3 aM3;\n"
                    + "layout(location=5) in vec2 aUv;\n"
                    + "layout(location=6) in vec4 aCol;\n"
                    + "out vec2 vUv; out vec4 vCol; out float vFog;\n"
                    + "void main() {\n"
                    + "  vec3 e = aM0 * aPos.x + aM1 * aPos.y + aM3;\n"
                    + "  gl_Position = gl_ProjectionMatrix * vec4(e, 1.0);\n"
                    + "  vUv = aUv; vCol = aCol;\n"
                    + "  vFog = clamp((gl_Fog.end - abs(e.z)) * gl_Fog.scale, 0.0, 1.0);\n"
                    + "}\n";

    private static final String FS =
            "#version 330 compatibility\n"
                    + "uniform sampler2D uTex; uniform int uMode; uniform int uFog;\n"
                    + "in vec2 vUv; in vec4 vCol; in float vFog;\n"
                    + "void main() {\n"
                    + "  vec4 c = vCol;\n"
                    + "  if (uMode == 1) c *= texture(uTex, vUv);\n"
                    + "  if (uFog == 1) c.rgb = mix(gl_Fog.color.rgb, c.rgb, vFog);\n"
                    + "  gl_FragColor = c;\n"
                    + "}\n";

    static boolean ready() {
        if (!tried) {
            tried = true;
            try {
                init();
                ok = true;
            } catch (Throwable t) {
                Apex.LOG.warn("GPU name tags unavailable, using the CPU batch: {}", t.toString());
            }
        }
        return ok;
    }

    private static int shader(int type, String src) {
        final int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, 35713) == 0) {
            throw new IllegalStateException("label shader: " + GL20.glGetShaderInfoLog(s, 4096));
        }
        return s;
    }

    private static void init() {
        if (!org.lwjgl.opengl.GLContext.getCapabilities().OpenGL43) {
            throw new IllegalStateException("OpenGL 4.3 not available");
        }
        final int v = shader(35633, VS), f = shader(35632, FS);
        prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, v);
        GL20.glAttachShader(prog, f);
        GL20.glLinkProgram(prog);
        if (GL20.glGetProgrami(prog, 35714) == 0) {
            throw new IllegalStateException(
                    "label program: " + GL20.glGetProgramInfoLog(prog, 2048));
        }
        GL20.glDeleteShader(v);
        GL20.glDeleteShader(f);
        uMode = GL20.glGetUniformLocation(prog, "uMode");
        uFog = GL20.glGetUniformLocation(prog, "uFog");
        final int uTex = GL20.glGetUniformLocation(prog, "uTex");

        stage = ByteBuffer.allocateDirect(CAP * VSIZE).order(ByteOrder.nativeOrder());
        ib = ByteBuffer.allocateDirect(ISIZE * 256).order(ByteOrder.nativeOrder());
        cmd = ByteBuffer.allocateDirect(16 * 256).order(ByteOrder.nativeOrder());

        final int prevVao = GL11.glGetInteger(34229),
                prevBuf = GL11.glGetInteger(34964),
                prevProg = GL11.glGetInteger(35725);
        try {
            vao = GL30.glGenVertexArrays();
            meshVbo = GL15.glGenBuffers();
            instVbo = GL15.glGenBuffers();
            cmdVbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(ARRAY, meshVbo);
            GL15.glBufferData(ARRAY, (long) CAP * VSIZE, STATIC);
            GL20.glVertexAttribPointer(0, 2, 5126, false, VSIZE, 0L);
            GL20.glVertexAttribPointer(5, 2, 5126, false, VSIZE, 8L);
            GL20.glVertexAttribPointer(6, 4, 5121, true, VSIZE, 16L);
            GL15.glBindBuffer(ARRAY, instVbo);
            instCap = (long) ISIZE * 256;
            GL15.glBufferData(ARRAY, instCap, STREAM);
            GL20.glVertexAttribPointer(1, 3, 5126, false, ISIZE, 0L);
            GL20.glVertexAttribPointer(2, 3, 5126, false, ISIZE, 12L);
            GL20.glVertexAttribPointer(3, 3, 5126, false, ISIZE, 24L);
            for (int a : new int[] {0, 1, 2, 3, 5, 6}) {
                GL20.glEnableVertexAttribArray(a);
            }
            for (int a = 1; a <= 3; a++) {
                GL33.glVertexAttribDivisor(a, 1);
            }
            GL20.glUseProgram(prog);
            GL20.glUniform1i(uTex, 0);
        } finally {
            GL20.glUseProgram(prevProg);
            GL30.glBindVertexArray(prevVao);
            GL15.glBindBuffer(ARRAY, prevBuf);
        }
    }

    static void frame() {
        if (resetPending || map.size() >= 12288 || cur > CAP - 8192) {
            map.clear();
            cur = 0;
            uploaded = 0;
            resetPending = false;
        }
        gn = 0;
    }

    static void invalidate() {
        resetPending = true;
    }

    static Gm get(String key) {
        return map.get(key);
    }

    static void put(String key, Gm g) {
        map.put(key, g);
    }

    private static int c255(float v) {
        final int i = (int) (v * 255.0F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static final float[] qv = new float[32];
    private static int qn;

    private static void vertex(float x, float y, float u, float v, int r, int g, int b, int a) {
        final int o = qn * 8;
        qv[o] = x;
        qv[o + 1] = y;
        qv[o + 2] = u;
        qv[o + 3] = v;
        qv[o + 4] = r;
        qv[o + 5] = g;
        qv[o + 6] = b;
        qv[o + 7] = a;
        if (++qn == 4) {
            qn = 0;
            put(0);
            put(1);
            put(2);
            put(0);
            put(2);
            put(3);
        }
    }

    private static void put(int k) {
        final float[] q = qv;
        final int o = k * 8;
        final float x = q[o], y = q[o + 1], u = q[o + 2], v = q[o + 3];
        final int r = (int) q[o + 4], g = (int) q[o + 5], b = (int) q[o + 6], a = (int) q[o + 7];
        final ByteBuffer s = stage;
        int p = cur * VSIZE;
        s.putFloat(p, x);
        s.putFloat(p + 4, y);
        s.putFloat(p + 8, u);
        s.putFloat(p + 12, v);
        s.put(p + 16, (byte) r);
        s.put(p + 17, (byte) g);
        s.put(p + 18, (byte) b);
        s.put(p + 19, (byte) a);
        cur++;
    }

    static Gm build(LabelBatch.Mesh rec, int half, int yOff) {
        int need = 6;
        for (int pass = 0; pass < 2; pass++) {
            final ArrayList<LabelBatch.Seg> l = pass == 0 ? rec.p0 : rec.p1;
            for (int i = 0; i < l.size(); i++) {
                final LabelBatch.Seg s = l.get(i);
                need += s.rects ? s.count / 8 * 6 : s.count / 32 * 6;
            }
        }
        if (cur + need > CAP) {
            return null;
        }
        final Gm g = new Gm();
        g.back = cur;
        final float l = -half - 1, t = -1 + yOff, r = half + 1, b = t + 9;
        vertex(l, t, 0, 0, 0, 0, 0, 64);
        vertex(l, b, 0, 0, 0, 0, 0, 64);
        vertex(r, b, 0, 0, 0, 0, 0, 64);
        vertex(r, t, 0, 0, 0, 0, 0, 64);
        for (int pass = 0; pass < 2; pass++) {
            final ArrayList<LabelBatch.Seg> src = pass == 0 ? rec.p0 : rec.p1;
            final ArrayList<GSeg> dst = pass == 0 ? g.p0 : g.p1;
            for (int i = 0; i < src.size(); i++) {
                final LabelBatch.Seg s = src.get(i);
                final GSeg o = new GSeg();
                o.engine = s.engine;
                o.tex = s.tex;
                o.rects = s.rects;
                o.first = cur;
                final float[] d = s.buf;
                if (s.rects) {
                    for (int q = 0; q < s.count; q += 8) {
                        for (int k = 0; k < 4; k++) {
                            final float px = (k == 0 || k == 3) ? d[q] : d[q + 2];
                            final float py = (k < 2) ? d[q + 1] : d[q + 3];
                            vertex(
                                    px,
                                    py,
                                    0,
                                    0,
                                    c255(d[q + 4]),
                                    c255(d[q + 5]),
                                    c255(d[q + 6]),
                                    c255(d[q + 7]));
                        }
                    }
                } else {
                    for (int q = 0; q < s.count; q += 8) {
                        vertex(
                                d[q],
                                d[q + 1],
                                d[q + 2],
                                d[q + 3],
                                c255(d[q + 4]),
                                c255(d[q + 5]),
                                c255(d[q + 6]),
                                c255(d[q + 7]));
                    }
                }
                o.count = cur - o.first;
                dst.add(o);
            }
        }
        return g;
    }

    static void queue(Gm g, float[] m) {
        if (gn == gms.length) {
            gms = java.util.Arrays.copyOf(gms, gn * 2);
        }
        if ((gn + 1) * ISIZE > ib.capacity()) {
            ib = grow(ib);
        }
        gms[gn] = g;
        final int p = gn * ISIZE;
        final ByteBuffer b = ib;
        b.putFloat(p, m[0]);
        b.putFloat(p + 4, m[1]);
        b.putFloat(p + 8, m[2]);
        b.putFloat(p + 12, m[4]);
        b.putFloat(p + 16, m[5]);
        b.putFloat(p + 20, m[6]);
        b.putFloat(p + 24, m[12]);
        b.putFloat(p + 28, m[13]);
        b.putFloat(p + 32, m[14]);
        gn++;
    }

    private static ByteBuffer grow(ByteBuffer b) {
        final ByteBuffer n =
                ByteBuffer.allocateDirect(b.capacity() * 2).order(ByteOrder.nativeOrder());
        final Buffer o = b;
        o.clear();
        n.put(b);
        return n;
    }

    private static void command(int count, int first, int base) {
        if ((cmdN + 1) * 16 > cmd.capacity()) {
            cmd = grow(cmd);
        }
        final int p = cmdN * 16;
        cmd.putInt(p, count);
        cmd.putInt(p + 4, 1);
        cmd.putInt(p + 8, first);
        cmd.putInt(p + 12, base);
        cmdN++;
    }

    private static long digest;

    static long takeDigest() {
        final long h = digest;
        digest = 0L;
        return h;
    }

    private static void flush() {
        if (cmdN == 0) {
            return;
        }
        long h = digest * 31L + cmdN;
        for (int i = 0; i + 8 <= cmdN * 16; i += 8) {
            h = h * 31L + cmd.getLong(i);
        }
        digest = h;
        final Buffer c = cmd;
        c.limit(cmdN * 16);
        c.position(0);
        final long bytes = (long) cmdN * 16;
        long at = RING.put(cmd, (int) bytes, 16);
        if (at >= 0L) {
            GL15.glBindBuffer(INDIRECT, RING.buffer());
            GL43.glMultiDrawArraysIndirect(4, at, cmdN, 0);
            c.clear();
            cmdN = 0;
            return;
        }
        GL15.glBindBuffer(INDIRECT, cmdVbo);
        at = 0L;
        if (bytes > CMD_CAP) {
            GL15.glBufferData(INDIRECT, cmd, STREAM);
            cmdInit = false;
        } else {
            if (!cmdInit || cmdOff + bytes > CMD_CAP) {
                GL15.glBufferData(INDIRECT, CMD_CAP, STREAM);
                cmdInit = true;
                cmdOff = 0L;
            }
            at = cmdOff;
            GL15.glBufferSubData(INDIRECT, at, cmd);
            cmdOff = (cmdOff + bytes + 15L) & ~15L;
        }
        GL43.glMultiDrawArraysIndirect(4, at, cmdN, 0);
        c.clear();
        cmdN = 0;
    }

    private static void setMode(int m) {
        if (mode != m) {
            mode = m;
            GL20.glUniform1i(uMode, m);
        }
    }

    private static void backdrops() {
        setMode(0);
        for (int i = 0; i < gn; i++) {
            command(6, gms[i].back, i);
        }
        flush();
    }

    private static void text(boolean second) {
        final ArrayList<GSeg> keys = new ArrayList<>(4);
        for (int i = 0; i < gn; i++) {
            final ArrayList<GSeg> l = second ? gms[i].p1 : gms[i].p0;
            for (int j = 0; j < l.size(); j++) {
                final GSeg s = l.get(j);
                if (!s.rects && find(keys, s) < 0) {
                    keys.add(s);
                }
            }
        }
        setMode(1);
        for (int k = 0; k < keys.size(); k++) {
            final GSeg key = keys.get(k);
            key.engine.bind(key.tex);
            for (int i = 0; i < gn; i++) {
                final ArrayList<GSeg> l = second ? gms[i].p1 : gms[i].p0;
                for (int j = 0; j < l.size(); j++) {
                    final GSeg s = l.get(j);
                    if (!s.rects && same(s, key)) {
                        command(s.count, s.first, i);
                    }
                }
            }
            flush();
        }
    }

    private static void bars(boolean second) {
        setMode(0);
        for (int i = 0; i < gn; i++) {
            final ArrayList<GSeg> l = second ? gms[i].p1 : gms[i].p0;
            for (int j = 0; j < l.size(); j++) {
                final GSeg s = l.get(j);
                if (s.rects) {
                    command(s.count, s.first, i);
                }
            }
        }
        flush();
    }

    private static boolean same(GSeg a, GSeg b) {
        return a.tex == b.tex || (a.tex != null && a.tex.equals(b.tex));
    }

    private static int find(ArrayList<GSeg> keys, GSeg s) {
        for (int i = 0; i < keys.size(); i++) {
            if (same(keys.get(i), s)) {
                return i;
            }
        }
        return -1;
    }

    static void draw() {
        if (gn == 0) {
            return;
        }
        final int prevProg = Bindings.program(),
                prevVao = Bindings.vao(),
                prevBuf = Bindings.arrayBuffer();
        try {
            if (!checked) {
                GL11.glGetError();
            }
            GL30.glBindVertexArray(vao);
            if (cur > uploaded) {
                final Buffer s = stage;
                s.limit(cur * VSIZE);
                s.position(uploaded * VSIZE);
                GL15.glBindBuffer(ARRAY, meshVbo);
                GL15.glBufferSubData(ARRAY, (long) uploaded * VSIZE, stage);
                s.clear();
                uploaded = cur;
            }
            final Buffer i = ib;
            i.limit(gn * ISIZE);
            i.position(0);
            final long need = (long) gn * ISIZE;
            final long ia = RING.put(ib, (int) need, ISIZE);
            if (ia >= 0L) {
                GL15.glBindBuffer(ARRAY, RING.buffer());
                GL20.glVertexAttribPointer(1, 3, 5126, false, ISIZE, ia);
                GL20.glVertexAttribPointer(2, 3, 5126, false, ISIZE, ia + 12L);
                GL20.glVertexAttribPointer(3, 3, 5126, false, ISIZE, ia + 24L);
                instRing = true;
            } else {
                GL15.glBindBuffer(ARRAY, instVbo);
                if (instRing) {
                    instRing = false;
                    GL20.glVertexAttribPointer(1, 3, 5126, false, ISIZE, 0L);
                    GL20.glVertexAttribPointer(2, 3, 5126, false, ISIZE, 12L);
                    GL20.glVertexAttribPointer(3, 3, 5126, false, ISIZE, 24L);
                }
                if (need > instCap) {
                    instCap = Math.max(need * 2L, (long) ISIZE * 256);
                    GL15.glBufferData(ARRAY, instCap, STREAM);
                }
                GL15.glBufferSubData(ARRAY, 0L, ib);
            }
            i.clear();

            GL20.glUseProgram(prog);
            mode = -1;
            GL20.glUniform1i(
                    uFog,
                    dev.apex.terrain.Fog.fogEnabled() && dev.apex.terrain.Fog.fogMode() == 9729
                            ? 1
                            : 0);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            GlStateManager.disableDepthTest();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(770, 771);

            backdrops();
            text(false);
            bars(false);
            GlStateManager.enableDepthTest();
            GlStateManager.depthMask(true);
            text(true);
            bars(true);

            if (!checked) {
                checked = true;
                final int err = GL11.glGetError();
                if (err != 0) {
                    throw new IllegalStateException(
                            "GL error 0x"
                                    + Integer.toHexString(err)
                                    + " on the first GPU label draw");
                }
            }
        } catch (Throwable t) {
            ok = false;
            Apex.LOG.warn("GPU name tags failed and are switched off: {}", t.toString());
        } finally {
            try {
                GL15.glBindBuffer(INDIRECT, 0);
                GL20.glUseProgram(prevProg);
                GL30.glBindVertexArray(prevVao);
                GL15.glBindBuffer(ARRAY, prevBuf);
            } catch (Throwable ignored) {
            }
            GlStateManager.enableLighting();
            GlStateManager.disableBlend();
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            gn = 0;
            cmdN = 0;
        }
    }
}
