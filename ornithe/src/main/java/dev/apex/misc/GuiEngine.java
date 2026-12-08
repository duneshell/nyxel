package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.font.FontBatch;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class GuiEngine {
    private GuiEngine() {}

    private static final int VSIZE = 24;
    private static long ringCap = 4L << 20, ringOff;
    private static final PersistRing RING = new PersistRing(16L << 20);
    private static int vaoRing;
    private static final int MODELVIEW = 5888;

    private static boolean tried, ok, failed;
    private static int depth;
    private static boolean on, busy;
    private static int prog, vao, vbo, uMode, uMV, rvao;
    private static int savedProg, savedVao, savedBuf;
    private static boolean vBlend, vAlpha, vTexOn;
    private static int vTex, vS = 770, vD = 771, vSA = 1, vDA;
    private static int unit, mode = MODELVIEW;
    private static boolean mvDirty = true;
    private static int begins, mirrorStrikes;
    private static long auditAt;

    private static boolean auditDue() {
        final long now = System.nanoTime();
        if (now - auditAt < 1_000_000_000L) {
            return false;
        }
        auditAt = now;
        return true;
    }

    private static boolean mirrorTrust = true, audited = true;
    private static int distrust;
    private static final float[] mv = new float[16];
    private static final FloatBuffer fb =
            ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private static ByteBuffer data =
            ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
    private static int vn;
    private static int runs;
    private static int[] rFirst = new int[64],
            rCount = new int[64],
            rTex = new int[64],
            rFlags = new int[64];
    private static int[] rS = new int[64], rD = new int[64], rSA = new int[64], rDA = new int[64];
    private static int[] rVbo = new int[64];
    private static float[] rMv = new float[64 * 16];
    private static final java.util.concurrent.ConcurrentLinkedQueue<int[]> DELETE =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final FloatBuffer IDENT =
            (FloatBuffer)
                    ByteBuffer.allocateDirect(64)
                            .order(ByteOrder.nativeOrder())
                            .asFloatBuffer()
                            .put(new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1})
                            .flip();

    private static final String VS =
            "#version 330 compatibility\n"
                    + "layout(location=0) in vec3 aPos;\n"
                    + "layout(location=1) in vec2 aUv;\n"
                    + "layout(location=2) in vec4 aCol;\n"
                    + "out vec2 vUv; out vec4 vCol;\n"
                    + "uniform mat4 uMV;\n"
                    + "void main() { gl_Position = gl_ProjectionMatrix * (uMV * vec4(aPos, 1.0)); vUv = aUv; vCol = aCol; }\n";

    private static final String FS =
            "#version 330 compatibility\n"
                    + "uniform sampler2D uTex; uniform int uMode;\n"
                    + "in vec2 vUv; in vec4 vCol;\n"
                    + "void main() { gl_FragColor = uMode == 1 ? vCol * texture(uTex, vUv) : vCol; }\n";

    public static boolean active() {
        return on;
    }

    private static boolean ready() {
        if (!tried) {
            tried = true;
            try {
                init();
                ok = true;
            } catch (Throwable t) {
                ok = false;
                Apex.LOG.warn(
                        "GUI engine unavailable, vanilla GUI drawing stays: {}", t.toString());
            }
        }
        return ok && !failed;
    }

    private static int shader(int type, String src) {
        final int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, 35713) == 0) {
            throw new IllegalStateException(
                    "gui shader: " + org.lwjgl.opengl.GL20.glGetShaderInfoLog(s, 4096));
        }
        return s;
    }

    private static void init() {
        final int v = shader(35633, VS), f = shader(35632, FS);
        prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, v);
        GL20.glAttachShader(prog, f);
        GL20.glLinkProgram(prog);
        if (GL20.glGetProgrami(prog, 35714) == 0) {
            throw new IllegalStateException("gui program: " + GL20.glGetProgramInfoLog(prog, 2048));
        }
        GL20.glDeleteShader(v);
        GL20.glDeleteShader(f);
        uMode = GL20.glGetUniformLocation(prog, "uMode");
        uMV = GL20.glGetUniformLocation(prog, "uMV");
        final int uTex = GL20.glGetUniformLocation(prog, "uTex");
        final int pv = GL11.glGetInteger(34229),
                pb = GL11.glGetInteger(34964),
                pp = GL11.glGetInteger(35725);
        try {
            vao = GL30.glGenVertexArrays();
            rvao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(rvao);
            GL20.glEnableVertexAttribArray(0);
            GL20.glEnableVertexAttribArray(1);
            GL20.glEnableVertexAttribArray(2);
            vbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(34962, vbo);
            GL15.glBufferData(34962, ringCap, 35040);
            ringOff = 0L;
            attribs();
            GL20.glEnableVertexAttribArray(0);
            GL20.glEnableVertexAttribArray(1);
            GL20.glEnableVertexAttribArray(2);
            GL20.glUseProgram(prog);
            GL20.glUniform1i(uTex, 0);
            GL20.glUniformMatrix4(uMV, false, IDENT);
        } finally {
            GL20.glUseProgram(pp);
            GL30.glBindVertexArray(pv);
            GL15.glBindBuffer(34962, pb);
        }
    }

    public static void begin(Object screen) {
        if (depth++ > 0 || !ready()) {
            return;
        }
        if (screen != null) {
            final String n = screen.getClass().getName();
            if (!n.startsWith("net.minecraft.") || n.endsWith(".TitleScreen")) {
                return;
            }
        }
        try {
            begins++;
            if (!mirrorTrust && ++distrust >= 512) {
                mirrorTrust = true;
                mirrorStrikes = 0;
                distrust = 0;
            }
            audited = !mirrorTrust || begins <= 8 || auditDue();
            if (!audited) {
                vBlend = LegionState.blend;
                vAlpha = LegionState.alpha;
                vTexOn = LegionState.tex0On;
                vTex = LegionState.tex0;
                vS = LegionState.blendSrc;
                vD = LegionState.blendDst;
                vSA = LegionState.blendSrcA;
                vDA = LegionState.blendDstA;
                unit = LegionState.unit;
                mode = MatrixMirror.mode();
                savedProg = 0;
                savedVao = 0;
                savedBuf = 0;
            } else {
                vBlend = GL11.glIsEnabled(3042);
                vAlpha = GL11.glIsEnabled(3008);
                vTexOn = GL11.glIsEnabled(3553);
                vTex = GL11.glGetInteger(32873);
                vS = GL11.glGetInteger(32969);
                vD = GL11.glGetInteger(32968);
                vSA = GL11.glGetInteger(32971);
                vDA = GL11.glGetInteger(32970);
                unit = GL11.glGetInteger(34016) - 33984;
                mode = GL11.glGetInteger(2976);
                savedProg = GL11.glGetInteger(35725);
                savedVao = GL11.glGetInteger(34229);
                savedBuf = GL11.glGetInteger(34964);
                final boolean mirrored =
                        vBlend == LegionState.blend
                                && vAlpha == LegionState.alpha
                                && unit == LegionState.unit
                                && mode == MatrixMirror.mode()
                                && vS == LegionState.blendSrc
                                && vD == LegionState.blendDst
                                && vSA == LegionState.blendSrcA
                                && vDA == LegionState.blendDstA
                                && (unit != 0
                                        || (vTexOn == LegionState.tex0On
                                                && vTex == LegionState.tex0));
                final boolean same = mirrored && savedProg == 0 && savedVao == 0 && savedBuf == 0;
                if (!same) {
                    final boolean mBlend = LegionState.blend, mAlpha = LegionState.alpha;
                    final int mUnit = LegionState.unit,
                            mTex = LegionState.tex0,
                            mS = LegionState.blendSrc,
                            mD = LegionState.blendDst,
                            mSA = LegionState.blendSrcA,
                            mDA = LegionState.blendDstA;
                    LegionState.blend = vBlend;
                    LegionState.alpha = vAlpha;
                    LegionState.blendSrc = vS;
                    LegionState.blendDst = vD;
                    LegionState.blendSrcA = vSA;
                    LegionState.blendDstA = vDA;
                    if (unit == 0) {
                        LegionState.tex0On = vTexOn;
                        LegionState.tex0 = vTex;
                    }
                    if (!mirrored && begins > 8 && mirrorTrust && ++mirrorStrikes >= 3) {
                        mirrorTrust = false;
                        Apex.LOG.warn(
                                "GUI engine: the state mirror differed from the driver three times; it asks the driver again. Last difference: blend {}/{} alpha {}/{} unit {}/{} matrix mode {}/{} texture {}/{} blend func {},{},{},{} / {},{},{},{} program {} vao {} buffer {}",
                                vBlend,
                                mBlend,
                                vAlpha,
                                mAlpha,
                                unit,
                                mUnit,
                                mode,
                                MatrixMirror.mode(),
                                vTex,
                                mTex,
                                vS,
                                vD,
                                vSA,
                                vDA,
                                mS,
                                mD,
                                mSA,
                                mDA,
                                savedProg,
                                savedVao,
                                savedBuf);
                    }
                }
            }
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("GUI engine off (cannot read GL state): {}", t.toString());
            return;
        }
        mvDirty = true;
        vn = 0;
        runs = 0;
        data.clear();
        on = true;
    }

    public static void end() {
        if (depth == 0) {
            return;
        }
        if (--depth > 0 || !on) {
            return;
        }
        try {
            flush();
            if (!busy && audited) {
                verify();
            }
        } finally {
            on = false;
        }
    }

    private static int verifyCount;

    private static void verify() {
        String bad = null;
        if (GL11.glIsEnabled(3042) != vBlend) {
            bad = "blend";
        } else if (GL11.glIsEnabled(3008) != vAlpha) {
            bad = "alpha test";
        } else if (GL11.glIsEnabled(3553) != vTexOn) {
            bad = "texture";
        } else if (unit == 0 && GL11.glGetInteger(32873) != vTex) {
            bad = "bound texture";
        } else if ((verifyCount++ & 63) == 0) {
            fb.clear();
            GL11.glGetFloat(2816, fb);
            if (Math.abs(fb.get(0) - FontBatch.r) > 0.01F
                    || Math.abs(fb.get(1) - FontBatch.g) > 0.01F
                    || Math.abs(fb.get(2) - FontBatch.b) > 0.01F
                    || Math.abs(fb.get(3) - FontBatch.a) > 0.01F) {
                bad = "colour";
            }
        }
        if (bad != null) {
            failed = true;
            Apex.LOG.warn(
                    "GUI engine switched off: GL {} state differs from the mirror (raw GL calls outside GlStateManager)",
                    bad);
        }
    }

    public static void blend(boolean b) {
        if (on && !busy) {
            vBlend = b;
        }
    }

    public static void func(int s, int d, int sa, int da) {
        if (on && !busy) {
            vS = s;
            vD = d;
            vSA = sa;
            vDA = da;
        }
    }

    public static void alpha(boolean b) {
        if (on && !busy) {
            vAlpha = b;
        }
    }

    public static void texOn(boolean b) {
        if (on && !busy && unit == 0) {
            vTexOn = b;
        }
    }

    public static void bind(int id) {
        if (on && !busy && unit == 0) {
            vTex = id;
        }
    }

    public static void dirty() {
        mvDirty = true;
    }

    public static void matrixMode(int m) {
        if (on && !busy) {
            flush();
            mode = m;
            mvDirty = true;
        }
    }

    public static void activeTexture(int t) {
        if (on && !busy) {
            flush();
            unit = t - 33984;
        }
    }

    private static boolean canRecord() {
        if (!on
                || busy
                || failed
                || unit != 0
                || mode != MODELVIEW
                || StreamVbo.compileDepth > 0
                || StreamVbo.suspended) {
            return false;
        }
        if (mvDirty) {
            try {
                MatrixMirror.modelview(fb);
                fb.get(mv, 0, 16);
                fb.clear();
            } catch (Throwable t) {
                failed = true;
                return false;
            }
            mvDirty = false;
        }
        return true;
    }

    private static void run(
            boolean textured, boolean blend, boolean alpha, int s, int d, int sa, int da) {
        final int tex = textured && vTexOn ? vTex : 0;
        final int flags = (blend ? 1 : 0) | (alpha ? 2 : 0);
        if (!blend) {
            s = d = sa = da = 0;
        }
        ensure((vn + 4) * VSIZE);
        final int last = runs - 1;
        if (last >= 0
                && rVbo[last] == 0
                && rTex[last] == tex
                && rFlags[last] == flags
                && rS[last] == s
                && rD[last] == d
                && rSA[last] == sa
                && rDA[last] == da) {
            rCount[last] += 4;
            return;
        }
        if (runs == rFirst.length) {
            growRuns();
        }
        rFirst[runs] = vn;
        rCount[runs] = 4;
        rTex[runs] = tex;
        rFlags[runs] = flags;
        rS[runs] = s;
        rD[runs] = d;
        rSA[runs] = sa;
        rDA[runs] = da;
        rVbo[runs] = 0;
        runs++;
    }

    private static void ensure(int need) {
        while (data.capacity() < need) {
            final ByteBuffer n =
                    ByteBuffer.allocateDirect(data.capacity() * 2).order(ByteOrder.nativeOrder());
            final Buffer o = data;
            o.clear();
            n.put(data);
            data = n;
        }
    }

    private static void growRuns() {
        final int n = runs * 2;
        rVbo = java.util.Arrays.copyOf(rVbo, n);
        rMv = java.util.Arrays.copyOf(rMv, n * 16);
        rFirst = java.util.Arrays.copyOf(rFirst, n);
        rCount = java.util.Arrays.copyOf(rCount, n);
        rTex = java.util.Arrays.copyOf(rTex, n);
        rFlags = java.util.Arrays.copyOf(rFlags, n);
        rS = java.util.Arrays.copyOf(rS, n);
        rD = java.util.Arrays.copyOf(rD, n);
        rSA = java.util.Arrays.copyOf(rSA, n);
        rDA = java.util.Arrays.copyOf(rDA, n);
    }

    private static void vertex(float x, float y, float z, float u, float v, int rgba) {
        final float[] m = mv;
        final ByteBuffer b = data;
        final int p = vn * VSIZE;
        b.putFloat(p, m[0] * x + m[4] * y + m[8] * z + m[12]);
        b.putFloat(p + 4, m[1] * x + m[5] * y + m[9] * z + m[13]);
        b.putFloat(p + 8, m[2] * x + m[6] * y + m[10] * z + m[14]);
        b.putFloat(p + 12, u);
        b.putFloat(p + 16, v);
        b.putInt(p + 20, rgba);
        vn++;
    }

    private static int c255(float v) {
        final int i = (int) (v * 255.0F + 0.5F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static int rgba(int r, int g, int b, int a) {
        return r | g << 8 | b << 16 | a << 24;
    }

    private static int current() {
        return rgba(c255(FontBatch.r), c255(FontBatch.g), c255(FontBatch.b), c255(FontBatch.a));
    }

    public static boolean fill(int x1, int y1, int x2, int y2, int argb) {
        if (!canRecord()) {
            return false;
        }
        if (x1 < x2) {
            final int t = x1;
            x1 = x2;
            x2 = t;
        }
        if (y1 < y2) {
            final int t = y1;
            y1 = y2;
            y2 = t;
        }
        final float a = (argb >> 24 & 0xFF) / 255.0F, r = (argb >> 16 & 0xFF) / 255.0F;
        final float g = (argb >> 8 & 0xFF) / 255.0F, b = (argb & 0xFF) / 255.0F;
        run(false, true, vAlpha, 770, 771, 1, 0);
        final int c = rgba(c255(r), c255(g), c255(b), c255(a));
        vertex(x1, y2, 0, 0, 0, c);
        vertex(x2, y2, 0, 0, 0, c);
        vertex(x2, y1, 0, 0, 0, c);
        vertex(x1, y1, 0, 0, 0, c);
        vBlend = false;
        vTexOn = true;
        vS = 770;
        vD = 771;
        vSA = 1;
        vDA = 0;
        FontBatch.r = r;
        FontBatch.g = g;
        FontBatch.b = b;
        FontBatch.a = a;
        return true;
    }

    public static boolean gradient(int x1, int y1, int x2, int y2, int c1, int c2, float z) {
        if (!canRecord()) {
            return false;
        }
        run(false, true, false, 770, 771, 1, 0);
        final int top = rgba(c1 >> 16 & 0xFF, c1 >> 8 & 0xFF, c1 & 0xFF, c1 >> 24 & 0xFF);
        final int bot = rgba(c2 >> 16 & 0xFF, c2 >> 8 & 0xFF, c2 & 0xFF, c2 >> 24 & 0xFF);
        vertex(x2, y1, z, 0, 0, top);
        vertex(x1, y1, z, 0, 0, top);
        vertex(x1, y2, z, 0, 0, bot);
        vertex(x2, y2, z, 0, 0, bot);
        vBlend = false;
        vAlpha = true;
        vTexOn = true;
        vS = 770;
        vD = 771;
        vSA = 1;
        vDA = 0;
        return true;
    }

    public static boolean quad(
            float x0,
            float y0,
            float x1,
            float y1,
            float z,
            float u0,
            float v0,
            float u1,
            float v1) {
        if (!canRecord()) {
            return false;
        }
        run(true, vBlend, vAlpha, vS, vD, vSA, vDA);
        final int c = current();
        vertex(x0, y1, z, u0, v1, c);
        vertex(x1, y1, z, u1, v1, c);
        vertex(x1, y0, z, u1, v0, c);
        vertex(x0, y0, z, u0, v0, c);
        return true;
    }

    public static boolean bytes(ByteBuffer src, int vertices) {
        if (!canRecord()) {
            return false;
        }
        if (vertices < 4 || (vertices & 3) != 0) {
            for (int i = 0; i < vertices; i += 4) {
                run(true, vBlend, vAlpha, vS, vD, vSA, vDA);
                for (int k = 0; k < 4 && i + k < vertices; k++) {
                    final int p = (i + k) * 20;
                    vertex(
                            src.getFloat(p),
                            src.getFloat(p + 4),
                            0,
                            src.getFloat(p + 8),
                            src.getFloat(p + 12),
                            src.getInt(p + 16));
                }
            }
            return true;
        }
        ensure((vn + vertices) * VSIZE);
        run(true, vBlend, vAlpha, vS, vD, vSA, vDA);
        rCount[runs - 1] += vertices - 4;
        final float[] m = mv;
        final ByteBuffer b = data;
        final float m0 = m[0],
                m1 = m[1],
                m2 = m[2],
                m4 = m[4],
                m5 = m[5],
                m6 = m[6],
                m12 = m[12],
                m13 = m[13],
                m14 = m[14];
        int p = vn * VSIZE;
        for (int i = 0, q = 0; i < vertices; i++, q += 20, p += VSIZE) {
            final float x = src.getFloat(q), y = src.getFloat(q + 4);
            b.putFloat(p, m0 * x + m4 * y + m12);
            b.putFloat(p + 4, m1 * x + m5 * y + m13);
            b.putFloat(p + 8, m2 * x + m6 * y + m14);
            b.putFloat(p + 12, src.getFloat(q + 8));
            b.putFloat(p + 16, src.getFloat(q + 12));
            b.putInt(p + 20, src.getInt(q + 16));
        }
        vn += vertices;
        return true;
    }

    public static boolean meshRun(float[] f, int[] c, int vertices) {
        if (vertices <= 0 || !canRecord()) {
            return false;
        }
        ensure((vn + vertices) * VSIZE);
        run(true, vBlend, vAlpha, vS, vD, vSA, vDA);
        rCount[runs - 1] += vertices - 4;
        final float[] m = mv;
        final ByteBuffer b = data;
        final float m0 = m[0],
                m1 = m[1],
                m2 = m[2],
                m4 = m[4],
                m5 = m[5],
                m6 = m[6],
                m8 = m[8],
                m9 = m[9],
                m10 = m[10],
                m12 = m[12],
                m13 = m[13],
                m14 = m[14];
        final int base = vn * VSIZE;
        Par.range(
                vertices,
                Par.MIN,
                new Fork.Part() {
                    @Override
                    public void run(int part, int from, int to) {
                        int p = base + from * VSIZE;
                        for (int i = from, k = from * 4; i < to; i++, k += 4) {
                            final float x = f[k], y = f[k + 1];
                            b.putFloat(p, m0 * x + m4 * y + m12);
                            b.putFloat(p + 4, m1 * x + m5 * y + m13);
                            b.putFloat(p + 8, m2 * x + m6 * y + m14);
                            b.putFloat(p + 12, f[k + 2]);
                            b.putFloat(p + 16, f[k + 3]);
                            b.putInt(p + 20, c[i]);
                            p += VSIZE;
                        }
                    }
                });
        vn += vertices;
        return true;
    }

    private static ByteBuffer upBuf;
    private static final int[] FREE = new int[8192];
    private static int FREE_N;

    public static int upload(float[] f, int[] c, int vertices) {
        if (!on || busy || failed) {
            return 0;
        }
        try {
            if (upBuf == null || upBuf.capacity() < vertices * VSIZE) {
                upBuf =
                        ByteBuffer.allocateDirect(Math.max(vertices * VSIZE, 65536))
                                .order(ByteOrder.nativeOrder());
            }
            final ByteBuffer b = upBuf;
            b.clear();
            Par.range(
                    vertices,
                    Par.MIN,
                    new Fork.Part() {
                        @Override
                        public void run(int part, int from, int to) {
                            int p = from * VSIZE;
                            for (int i = from, k = from * 4; i < to; i++, k += 4) {
                                b.putFloat(p, f[k]);
                                b.putFloat(p + 4, f[k + 1]);
                                b.putFloat(p + 8, 0.0F);
                                b.putFloat(p + 12, f[k + 2]);
                                b.putFloat(p + 16, f[k + 3]);
                                b.putInt(p + 20, c[i]);
                                p += VSIZE;
                            }
                        }
                    });
            b.position(0);
            b.limit(vertices * VSIZE);
            final int known = dev.apex.gl.LazyState.arrayBuffer();
            final int prev = known >= 0 ? known : GL11.glGetInteger(34964);
            final int id = FREE_N > 0 ? FREE[--FREE_N] : GL15.glGenBuffers();
            GL15.glBindBuffer(34962, id);
            GL15.glBufferData(34962, b, 35044);
            GL15.glBindBuffer(34962, prev);
            return id;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void release(int[] ids) {
        DELETE.add(ids);
    }

    public static boolean retainedRun(int id, int vertices) {
        if (id == 0 || vertices <= 0 || !canRecord()) {
            return false;
        }
        if (runs == rFirst.length) {
            growRuns();
        }
        final int r = runs;
        rFirst[r] = vn;
        rCount[r] = vertices;
        rTex[r] = vTexOn ? vTex : 0;
        rFlags[r] = (vBlend ? 1 : 0) | (vAlpha ? 2 : 0);
        rS[r] = vBlend ? vS : 0;
        rD[r] = vBlend ? vD : 0;
        rSA[r] = vBlend ? vSA : 0;
        rDA[r] = vBlend ? vDA : 0;
        rVbo[r] = id;
        System.arraycopy(mv, 0, rMv, r * 16, 16);
        runs++;
        return true;
    }

    public static boolean rects(float[] rc, int count) {
        if (!canRecord()) {
            return false;
        }
        for (int o = 0; o < count; o += 8) {
            run(false, vBlend, vAlpha, vS, vD, vSA, vDA);
            final int c = rgba(c255(rc[o + 4]), c255(rc[o + 5]), c255(rc[o + 6]), c255(rc[o + 7]));
            for (int k = 0; k < 4; k++) {
                vertex(
                        k == 0 || k == 3 ? rc[o] : rc[o + 2],
                        k < 2 ? rc[o + 1] : rc[o + 3],
                        0,
                        0,
                        0,
                        c);
            }
        }
        return true;
    }

    public static void flush() {
        if (!DELETE.isEmpty()) {
            int[] ids;
            while ((ids = DELETE.poll()) != null) {
                for (int id : ids) {
                    if (id != 0) {
                        if (FREE_N < FREE.length) {
                            FREE[FREE_N++] = id;
                        } else {
                            dev.apex.gl.Del.buffer(id);
                        }
                    }
                }
            }
        }
        if (runs == 0 || busy) {
            return;
        }
        busy = true;
        try {
            draw();
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("GUI engine failed and is switched off: {}", t.toString());
        } finally {
            vn = 0;
            runs = 0;
            data.clear();
            try {
                GL20.glUseProgram(savedProg);
                GL30.glBindVertexArray(savedVao);
                GL15.glBindBuffer(34962, savedBuf);
                restore();
            } catch (Throwable ignored) {
                failed = true;
            }
            busy = false;
        }
    }

    private static void draw() {
        final Buffer b = data;
        b.limit(vn * VSIZE);
        b.position(0);
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(34962, vbo);
        final long bytes = (long) vn * VSIZE;
        final long pr = RING.put(data, (int) bytes, VSIZE);
        int base;
        if (pr >= 0L) {
            if (vaoRing != RING.buffer()) {
                vaoRing = RING.buffer();
                GL15.glBindBuffer(34962, vaoRing);
                attribs();
            }
            base = (int) (pr / VSIZE);
        } else {
            if (vaoRing != 0) {
                vaoRing = 0;
                attribs();
            }
            if (bytes > ringCap / 2) {
                while (ringCap / 2 < bytes) {
                    ringCap <<= 1;
                }
                GL15.glBufferData(34962, ringCap, 35040);
                ringOff = 0L;
            } else if (ringOff + bytes > ringCap) {
                GL15.glBufferData(34962, ringCap, 35040);
                ringOff = 0L;
            }
            GL15.glBufferSubData(34962, ringOff, data);
            base = (int) (ringOff / VSIZE);
            ringOff += bytes;
        }
        b.clear();
        GL20.glUseProgram(prog);
        int mode = -1;
        boolean retained = false;
        for (int i = 0; i < runs; i++) {
            final int tex = rTex[i];
            final int m = tex != 0 ? 1 : 0;
            if (m == 1) {
                GlStateManager.bindTexture(tex);
            }
            if (m != mode) {
                mode = m;
                GL20.glUniform1i(uMode, m);
            }
            if ((rFlags[i] & 1) != 0) {
                GlStateManager.enableBlend();
                GlStateManager.blendFuncSeparate(rS[i], rD[i], rSA[i], rDA[i]);
            } else {
                GlStateManager.disableBlend();
            }
            if ((rFlags[i] & 2) != 0) {
                GlStateManager.enableAlphaTest();
            } else {
                GlStateManager.disableAlphaTest();
            }
            if (rVbo[i] != 0) {
                if (!retained) {
                    GL30.glBindVertexArray(rvao);
                    retained = true;
                }
                GL15.glBindBuffer(34962, rVbo[i]);
                attribs();
                fb.clear();
                fb.put(rMv, i * 16, 16).flip();
                GL20.glUniformMatrix4(uMV, false, fb);
                GL11.glDrawArrays(GL11.GL_QUADS, 0, rCount[i]);
                fb.clear();
                continue;
            }
            if (retained) {
                retained = false;
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(34962, vbo);
                GL20.glUniformMatrix4(uMV, false, IDENT);
            }
            GL11.glDrawArrays(GL11.GL_QUADS, rFirst[i] + base, rCount[i]);
        }
        if (retained) {
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(34962, vbo);
            GL20.glUniformMatrix4(uMV, false, IDENT);
        }
    }

    private static void attribs() {
        GL20.glVertexAttribPointer(0, 3, 5126, false, VSIZE, 0L);
        GL20.glVertexAttribPointer(1, 2, 5126, false, VSIZE, 12L);
        GL20.glVertexAttribPointer(2, 4, 5121, true, VSIZE, 20L);
    }

    private static void restore() {
        if (vTex != 0 || unit == 0) {
            GlStateManager.bindTexture(vTex);
        }
        if (vBlend) {
            GlStateManager.enableBlend();
        } else {
            GlStateManager.disableBlend();
        }
        GlStateManager.blendFuncSeparate(vS, vD, vSA, vDA);
        if (vAlpha) {
            GlStateManager.enableAlphaTest();
        } else {
            GlStateManager.disableAlphaTest();
        }
        if (vTexOn) {
            GlStateManager.enableTexture();
        } else {
            GlStateManager.disableTexture();
        }
        GlStateManager.color4f(FontBatch.r, FontBatch.g, FontBatch.b, FontBatch.a);
    }
}
