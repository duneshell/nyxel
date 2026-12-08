package dev.apex.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.BitSet;
import org.lwjgl.opengl.ARBMultitexture;
import org.lwjgl.opengl.ARBShaderObjects;
import org.lwjgl.opengl.ARBVertexBufferObject;
import org.lwjgl.opengl.EXTBlendFuncSeparate;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class LazyState {
    private LazyState() {}

    private static final int MV = 5888, TEXM = 5890, UNIT0 = 33984, TEX2D = 3553, UC = 9;
    private static final int[] UCAP = {3552, 3553, 32879, 34067, 3168, 3169, 3170, 3171, 34037};

    private static Thread owner;
    private static boolean any, compile, hadState, off;
    private static int curGen = 1, curList;
    private static boolean useArb, arbKnown;

    public static boolean enabled() {
        return LazyConfig.enabled();
    }

    private static boolean mineS() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        return mine();
    }

    public static int programNow() {
        return prog;
    }

    private static long learnAt;

    public static int learnProgram() {
        final long t = System.nanoTime();
        if (t - learnAt < 2_000_000L || Thread.currentThread() != owner) {
            return -1;
        }
        learnAt = t;
        prog = GL11.glGetInteger(35725);
        return prog;
    }

    public static void invMode() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (Thread.currentThread() == owner) {
            appliedMode = -1;
            tKnown[0] = tKnown[1] = false;
            tDirty[0] = tDirty[1] = false;
        }
    }

    public static boolean live() {
        return !off && !compile && Thread.currentThread() == owner && LazyConfig.enabled();
    }

    public static boolean ownerNow() {
        return Thread.currentThread() == owner && !compile;
    }

    public static int capState(int cap) {
        return cap >>> 16 == 0 ? pend[cap] : 0;
    }

    public static int unitCap(int unit, int cap) {
        final int ui = ucIdx(cap);
        return ui < 0 ? 0 : pendU[unit * UC + ui];
    }

    public static void flushPending() {
        if (any) {
            flushAll();
        }
    }

    public static void syncD() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
    }

    private static boolean mine() {
        final Thread t = Thread.currentThread(), o = owner;
        if (off) {
            return false;
        }
        if (t == o) {
            return true;
        }
        if (o == null) {
            owner = t;
            return true;
        }
        return false;
    }

    private static final byte[] pend = new byte[65536], app = new byte[65536];
    private static final int[] gen = new int[65536];
    private static final boolean[] inList = new boolean[65536];
    private static final int[] dirty = new int[512];
    private static int nd;

    private static final byte[] pendU = new byte[32 * UC], appU = new byte[32 * UC];
    private static final int[] genU = new int[32 * UC];
    private static final boolean[] inU = new boolean[32 * UC];
    private static final int[] dirtyU = new int[512];
    private static int nu;

    private static int ucIdx(int cap) {
        switch (cap) {
            case 3552:
                return 0;
            case 3553:
                return 1;
            case 32879:
                return 2;
            case 34067:
                return 3;
            case 3168:
                return 4;
            case 3169:
                return 5;
            case 3170:
                return 6;
            case 3171:
                return 7;
            case 34037:
                return 8;
            default:
                return -1;
        }
    }

    private static void setCap(int cap, byte v) {
        final int ui = ucIdx(cap);
        if (ui >= 0) {
            final int k = pendUnit * UC + ui;
            pendU[k] = v;
            if (!inU[k]) {
                if (nu == dirtyU.length) {
                    flushTex();
                }
                inU[k] = true;
                dirtyU[nu++] = k;
            }
        } else {
            pend[cap] = v;
            if (!inList[cap]) {
                if (nd == dirty.length) {
                    flushCaps();
                }
                inList[cap] = true;
                dirty[nd++] = cap;
            }
        }
        any = true;
    }

    public static void glEnable(int cap) {
        if (cap >>> 16 != 0 || !mineS()) {
            GL11.glEnable(cap);
        } else if (compile) {
            hadState = true;
            GL11.glEnable(cap);
        } else {
            setCap(cap, (byte) 2);
        }
    }

    public static void glDisable(int cap) {
        if (cap >>> 16 != 0 || !mineS()) {
            GL11.glDisable(cap);
        } else if (compile) {
            hadState = true;
            GL11.glDisable(cap);
        } else {
            setCap(cap, (byte) 1);
        }
    }

    private static void flushCaps() {
        for (int i = 0; i < nd; i++) {
            final int cap = dirty[i];
            inList[cap] = false;
            final byte v = pend[cap], a = gen[cap] == curGen ? app[cap] : 0;
            if (v != a) {
                if (v == 2) {
                    GL11.glEnable(cap);
                } else {
                    GL11.glDisable(cap);
                }
                app[cap] = v;
                gen[cap] = curGen;
            }
        }
        nd = 0;
    }

    private static final int[] pendTex = new int[32], appTex = new int[32];
    private static int texDirty, pendUnit, appUnit;

    static {
        Arrays.fill(pendTex, -1);
        Arrays.fill(appTex, -1);
    }

    private static void activate(int u) {
        if (appUnit == u) {
            return;
        }
        realActive(UNIT0 + u);
        appUnit = u;
    }

    private static void realActive(int e) {
        if (!arbKnown) {
            arbKnown = true;
            try {
                useArb = !org.lwjgl.opengl.GLContext.getCapabilities().OpenGL13;
            } catch (Throwable t) {
                useArb = false;
            }
        }
        if (useArb) {
            ARBMultitexture.glActiveTextureARB(e);
        } else {
            GL13.glActiveTexture(e);
        }
    }

    private static void flushTex() {
        for (int i = 0; i < nu; i++) {
            final int k = dirtyU[i];
            inU[k] = false;
            final byte v = pendU[k], a = genU[k] == curGen ? appU[k] : 0;
            if (v != a) {
                activate(k / UC);
                if (v == 2) {
                    GL11.glEnable(UCAP[k % UC]);
                } else {
                    GL11.glDisable(UCAP[k % UC]);
                }
                appU[k] = v;
                genU[k] = curGen;
            }
        }
        nu = 0;
        if (texDirty != 0) {
            for (int u = 0; u < 32; u++) {
                if ((texDirty >>> u & 1) != 0) {
                    activate(u);
                    GL11.glBindTexture(TEX2D, pendTex[u]);
                    appTex[u] = pendTex[u];
                }
            }
            texDirty = 0;
        }
        if (appUnit != pendUnit) {
            activate(pendUnit);
        }
    }

    public static void glBindTexture(int target, int tex) {
        if (!mineS()) {
            GL11.glBindTexture(target, tex);
        } else if (compile) {
            hadState = true;
            GL11.glBindTexture(target, tex);
        } else if (target != TEX2D) {
            syncU();
            GL11.glBindTexture(target, tex);
        } else {
            final int u = pendUnit;
            pendTex[u] = tex;
            if (appTex[u] != tex) {
                texDirty |= 1 << u;
            } else {
                texDirty &= ~(1 << u);
            }
            any = true;
        }
    }

    private static int[] tpv = new int[4096 * 4];
    private static volatile boolean tpvStale;

    public static void glTexParameteri(int target, int pname, int v) {
        final int k = pname - 10240;
        if (target == TEX2D && k >= 0 && k < 4 && mine() && !compile) {
            final int tex = pendTex[pendUnit];
            if (tex > 0 && tex < 1 << 20) {
                if (tpvStale) {
                    tpvStale = false;
                    Arrays.fill(tpv, 0);
                }
                if (tex * 4 + 3 >= tpv.length) {
                    tpv = Arrays.copyOf(tpv, Math.max(tpv.length * 2, tex * 4 + 4));
                }
                final int i = tex * 4 + k;
                if (tpv[i] != v) {
                    syncU();
                    GL11.glTexParameteri(target, pname, v);
                    tpv[i] = v;
                }
                return;
            }
        }
        sync();
        GL11.glTexParameteri(target, pname, v);
    }

    public static void invTex() {
        if (Thread.currentThread() == owner) {
            Arrays.fill(tpv, 0);
        }
    }

    private static void clearTex(int t) {
        if (Thread.currentThread() != owner) {
            tpvStale = true;
        } else if (t > 0 && t * 4 + 3 < tpv.length) {
            Arrays.fill(tpv, t * 4, t * 4 + 4, 0);
        }
    }

    private static void unbindDeleted(int t) {
        if (Thread.currentThread() == owner) {
            for (int u = 0; u < pendTex.length; u++) {
                if (pendTex[u] == t) {
                    pendTex[u] = 0;
                }
            }
        }
    }

    public static void glActiveTexture(int e) {
        final int u = e - UNIT0;
        if (!mineS()) {
            realActive(e);
        } else if (compile) {
            hadState = true;
            realActive(e);
        } else if (u < 0 || u > 31) {
            sync();
            off = true;
            realActive(e);
        } else {
            pendUnit = u;
            any = true;
        }
    }

    public static void glActiveTextureARB(int e) {
        glActiveTexture(e);
    }

    public static void glDeleteTextures(int t) {
        sync();
        clearTex(t);
        GL11.glDeleteTextures(t);
        forgetBinds();
        unbindDeleted(t);
    }

    public static void glDeleteTextures(IntBuffer t) {
        sync();
        for (int i = t.position(); i < t.limit(); i++) {
            clearTex(t.get(i));
        }
        GL11.glDeleteTextures(t);
        forgetBinds();
        for (int i = t.position(); i < t.limit(); i++) {
            unbindDeleted(t.get(i));
        }
    }

    private static void forgetBinds() {
        if (Thread.currentThread() == owner) {
            Arrays.fill(appTex, -1);
        }
    }

    private static final int CAP = 2048;
    private static final byte[] opT = new byte[CAP];
    private static final double[] opD = new double[CAP * 16];
    private static final int[] markI = new int[64], markM = new int[64];
    private static int n, nm, desiredMode = MV, appliedMode = MV;
    private static final ByteBuffer bb =
            ByteBuffer.allocateDirect(128).order(ByteOrder.nativeOrder());
    private static final FloatBuffer fb = bb.asFloatBuffer();
    private static final DoubleBuffer db = bb.asDoubleBuffer();

    private static final byte MODE = 1,
            PUSH = 2,
            POP = 3,
            LOADID = 4,
            TRF = 5,
            TRD = 6,
            ROF = 7,
            ROD = 8,
            SCF = 9,
            SCD = 10,
            ORTHO = 11,
            MULTF = 12,
            MULTD = 13,
            LOADF = 14,
            LOADD = 15;

    private static int add(int t) {
        if (n + 1 >= CAP) {
            flushMatrix();
        }
        opT[n] = (byte) t;
        any = true;
        return n++ * 16;
    }

    private static boolean direct() {
        if (compile) {
            matList = true;
            return true;
        }
        if (desiredMode == TEXM) {
            flushMatrix();
            activate(pendUnit);
            return true;
        }
        return false;
    }

    public static void glMatrixMode(int m) {
        if (m != MV && LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (!mine()) {
            GL11.glMatrixMode(m);
            return;
        }
        if (compile) {
            hadState = true;
            GL11.glMatrixMode(m);
            return;
        }
        if (m == desiredMode) {
            return;
        }
        if (n > 0 && opT[n - 1] == MODE) {
            final int pm = (int) opD[(n - 1) * 16 + 1];
            n--;
            desiredMode = pm;
            if (m == pm) {
                return;
            }
        }
        final int b = add(MODE);
        opD[b] = m;
        opD[b + 1] = desiredMode;
        desiredMode = m;
    }

    public static void glPushMatrix() {
        if (!mine() || direct()) {
            GL11.glPushMatrix();
            return;
        }
        if (nm == markI.length) {
            flushMatrix();
        }
        if (n + 2 >= CAP) {
            flushMatrix();
        }
        markI[nm] = n;
        markM[nm++] = desiredMode;
        add(PUSH);
    }

    private static boolean sameMode(int from, int mode) {
        int m = mode;
        for (int i = from + 1; i < n; i++) {
            if (opT[i] == MODE) {
                m = (int) opD[i * 16];
            } else if (m != mode) {
                return false;
            }
        }
        return m == mode;
    }

    public static void glPopMatrix() {
        if (!mine() || direct()) {
            GL11.glPopMatrix();
            return;
        }
        if (nm > 0 && markM[nm - 1] == desiredMode && sameMode(markI[nm - 1], desiredMode)) {
            n = markI[--nm];
            return;
        }
        if (nm > 0) {
            flushMatrix();
        }
        add(POP);
    }

    public static void glLoadIdentity() {
        if (!mine() || direct()) {
            GL11.glLoadIdentity();
            return;
        }
        add(LOADID);
    }

    public static void glTranslatef(float x, float y, float z) {
        if (!mine() || direct()) {
            GL11.glTranslatef(x, y, z);
            return;
        }
        final int b = add(TRF);
        opD[b] = x;
        opD[b + 1] = y;
        opD[b + 2] = z;
    }

    public static void glTranslated(double x, double y, double z) {
        if (!mine() || direct()) {
            GL11.glTranslated(x, y, z);
            return;
        }
        final int b = add(TRD);
        opD[b] = x;
        opD[b + 1] = y;
        opD[b + 2] = z;
    }

    public static void glRotatef(float a, float x, float y, float z) {
        if (!mine() || direct()) {
            GL11.glRotatef(a, x, y, z);
            return;
        }
        final int b = add(ROF);
        opD[b] = a;
        opD[b + 1] = x;
        opD[b + 2] = y;
        opD[b + 3] = z;
    }

    public static void glRotated(double a, double x, double y, double z) {
        if (!mine() || direct()) {
            GL11.glRotated(a, x, y, z);
            return;
        }
        final int b = add(ROD);
        opD[b] = a;
        opD[b + 1] = x;
        opD[b + 2] = y;
        opD[b + 3] = z;
    }

    public static void glScalef(float x, float y, float z) {
        if (!mine() || direct()) {
            GL11.glScalef(x, y, z);
            return;
        }
        final int b = add(SCF);
        opD[b] = x;
        opD[b + 1] = y;
        opD[b + 2] = z;
    }

    public static void glScaled(double x, double y, double z) {
        if (!mine() || direct()) {
            GL11.glScaled(x, y, z);
            return;
        }
        final int b = add(SCD);
        opD[b] = x;
        opD[b + 1] = y;
        opD[b + 2] = z;
    }

    public static void glOrtho(double l, double r, double bo, double t, double zn, double zf) {
        if (!mine() || direct()) {
            GL11.glOrtho(l, r, bo, t, zn, zf);
            return;
        }
        final int b = add(ORTHO);
        opD[b] = l;
        opD[b + 1] = r;
        opD[b + 2] = bo;
        opD[b + 3] = t;
        opD[b + 4] = zn;
        opD[b + 5] = zf;
    }

    public static void glMultMatrix(FloatBuffer m) {
        if (!mine() || m.remaining() < 16 || direct()) {
            GL11.glMultMatrix(m);
            return;
        }
        final int b = add(MULTF), p = m.position();
        for (int i = 0; i < 16; i++) {
            opD[b + i] = m.get(p + i);
        }
    }

    public static void glMultMatrix(DoubleBuffer m) {
        if (!mine() || m.remaining() < 16 || direct()) {
            GL11.glMultMatrix(m);
            return;
        }
        final int b = add(MULTD), p = m.position();
        for (int i = 0; i < 16; i++) {
            opD[b + i] = m.get(p + i);
        }
    }

    public static void glLoadMatrix(FloatBuffer m) {
        if (!mine() || m.remaining() < 16 || direct()) {
            GL11.glLoadMatrix(m);
            return;
        }
        final int b = add(LOADF), p = m.position();
        for (int i = 0; i < 16; i++) {
            opD[b + i] = m.get(p + i);
        }
    }

    public static void glLoadMatrix(DoubleBuffer m) {
        if (!mine() || m.remaining() < 16 || direct()) {
            GL11.glLoadMatrix(m);
            return;
        }
        final int b = add(LOADD), p = m.position();
        for (int i = 0; i < 16; i++) {
            opD[b + i] = m.get(p + i);
        }
    }

    private static boolean mul(byte t) {
        return t >= TRF && t <= ORTHO || t == MULTF || t == MULTD;
    }

    private static final double[] ca = new double[16], cm = new double[16], ct = new double[16];

    private static void ident(double[] m) {
        Arrays.fill(m, 0.0);
        m[0] = m[5] = m[10] = m[15] = 1.0;
    }

    private static void opMatrix(int i, double[] m) {
        final int b = i * 16;
        switch (opT[i]) {
            case TRF:
            case TRD:
                ident(m);
                m[12] = opD[b];
                m[13] = opD[b + 1];
                m[14] = opD[b + 2];
                break;
            case SCF:
            case SCD:
                ident(m);
                m[0] = opD[b];
                m[5] = opD[b + 1];
                m[10] = opD[b + 2];
                break;
            case ROF:
            case ROD:
                {
                    ident(m);
                    double x = opD[b + 1], y = opD[b + 2], z = opD[b + 3];
                    final double len = Math.sqrt(x * x + y * y + z * z);
                    if (len > 0.0) {
                        x /= len;
                        y /= len;
                        z /= len;
                        final double r = Math.toRadians(opD[b]),
                                c = Math.cos(r),
                                s = Math.sin(r),
                                q = 1.0 - c;
                        m[0] = q * x * x + c;
                        m[4] = q * x * y - s * z;
                        m[8] = q * x * z + s * y;
                        m[1] = q * x * y + s * z;
                        m[5] = q * y * y + c;
                        m[9] = q * y * z - s * x;
                        m[2] = q * x * z - s * y;
                        m[6] = q * y * z + s * x;
                        m[10] = q * z * z + c;
                    }
                    break;
                }
            case ORTHO:
                {
                    ident(m);
                    final double l = opD[b],
                            r = opD[b + 1],
                            bo = opD[b + 2],
                            t = opD[b + 3],
                            zn = opD[b + 4],
                            zf = opD[b + 5];
                    m[0] = 2.0 / (r - l);
                    m[5] = 2.0 / (t - bo);
                    m[10] = -2.0 / (zf - zn);
                    m[12] = -(r + l) / (r - l);
                    m[13] = -(t + bo) / (t - bo);
                    m[14] = -(zf + zn) / (zf - zn);
                    break;
                }
            default:
                System.arraycopy(opD, b, m, 0, 16);
        }
    }

    private static void times(double[] a, double[] m) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                ct[c * 4 + r] =
                        a[r] * m[c * 4]
                                + a[4 + r] * m[c * 4 + 1]
                                + a[8 + r] * m[c * 4 + 2]
                                + a[12 + r] * m[c * 4 + 3];
            }
        }
        System.arraycopy(ct, 0, a, 0, 16);
    }

    private static final int TD = 48;
    private static final double[][] tCur = new double[2][16];
    private static final double[][][] tStk = new double[2][TD][16];
    private static final int[] tSp = new int[2];
    private static final boolean[] tKnown = new boolean[2], tDirty = new boolean[2];

    private static int tIdx(int m) {
        return m == MV ? 0 : m == 5889 ? 1 : -1;
    }

    private static void realMode(int m) {
        if (m != appliedMode) {
            GL11.glMatrixMode(m);
            appliedMode = m;
        }
    }

    private static void loadReal(double[] m) {
        fb.clear();
        for (int q = 0; q < 16; q++) {
            fb.put(q, (float) m[q]);
        }
        fb.limit(16);
        GL11.glLoadMatrix(fb);
    }

    private static void materialize(int k) {
        realMode(k == 0 ? MV : 5889);
        for (int j = 0; j < tSp[k]; j++) {
            loadReal(tStk[k][j]);
            GL11.glPushMatrix();
        }
        loadReal(tCur[k]);
        tSp[k] = 0;
        tDirty[k] = false;
    }

    private static void materializeAll() {
        if (Thread.currentThread() == owner && !compile) {
            for (int k = 0; k < 2; k++) {
                if (tKnown[k] && tSp[k] > 0) {
                    materialize(k);
                }
            }
            if (appliedMode != desiredMode && appliedMode != -1) {
                realMode(desiredMode);
            }
        }
    }

    public static void syncF() {
        sync();
        materializeAll();
    }

    public static void invF() {
        invAll();
        invMode();
    }

    private static void flushMatrix() {
        boolean abs = tKnown[0] || tKnown[1];
        for (int i = 0; !abs && i < n; i++) {
            final byte t = opT[i];
            abs = t == LOADID || t == LOADF || t == LOADD;
        }
        if (abs) {
            flushMatrixAbs();
        } else {
            flushMatrixOld();
        }
    }

    private static void flushMatrixAbs() {
        int mode = desiredMode;
        for (int i = 0; i < n; i++) {
            if (opT[i] == MODE) {
                mode = (int) opD[i * 16 + 1];
                break;
            }
        }
        for (int i = 0; i < n; i++) {
            final byte t = opT[i];
            final int b = i * 16;
            if (t == MODE) {
                mode = (int) opD[b];
                continue;
            }
            final int k = tIdx(mode);
            if (k < 0) {
                realMode(mode);
                replay(i);
            } else if (t == PUSH) {
                if (!tKnown[k]) {
                    realMode(mode);
                    replay(i);
                } else if (tSp[k] < TD) {
                    System.arraycopy(tCur[k], 0, tStk[k][tSp[k]++], 0, 16);
                } else {
                    materialize(k);
                    realMode(mode);
                    replay(i);
                }
            } else if (t == POP) {
                if (tKnown[k] && tSp[k] > 0) {
                    System.arraycopy(tStk[k][--tSp[k]], 0, tCur[k], 0, 16);
                    tDirty[k] = true;
                } else {
                    realMode(mode);
                    replay(i);
                    tKnown[k] = false;
                    tDirty[k] = false;
                }
            } else if (t == LOADID || t == LOADF || t == LOADD) {
                if (t == LOADID) {
                    ident(tCur[k]);
                } else {
                    opMatrix(i, tCur[k]);
                }
                if (!tKnown[k]) {
                    tKnown[k] = true;
                    tSp[k] = 0;
                }
                tDirty[k] = true;
            } else if (tKnown[k]) {
                opMatrix(i, cm);
                times(tCur[k], cm);
                tDirty[k] = true;
            } else {
                realMode(mode);
                replay(i);
            }
        }
        n = 0;
        nm = 0;
        for (int k = 0; k < 2; k++) {
            if (tKnown[k] && tDirty[k]) {
                realMode(k == 0 ? MV : 5889);
                loadReal(tCur[k]);
                tDirty[k] = false;
            }
        }
        realMode(desiredMode);
    }

    private static void flushMatrixOld() {
        int i = 0;
        while (i < n) {
            final byte t = opT[i];
            if (mul(t) || t == LOADID || t == LOADF || t == LOADD) {
                int j = i + 1;
                while (j < n && mul(opT[j])) {
                    j++;
                }
                if (j - i >= 2) {
                    final boolean load = !mul(t);
                    int k = i;
                    if (load) {
                        if (t == LOADID) {
                            ident(ca);
                        } else {
                            System.arraycopy(opD, i * 16, ca, 0, 16);
                        }
                        k++;
                    } else {
                        ident(ca);
                    }
                    for (; k < j; k++) {
                        opMatrix(k, cm);
                        times(ca, cm);
                    }
                    fb.clear();
                    for (int q = 0; q < 16; q++) {
                        fb.put(q, (float) ca[q]);
                    }
                    fb.limit(16);
                    if (load) {
                        GL11.glLoadMatrix(fb);
                    } else {
                        GL11.glMultMatrix(fb);
                    }
                    i = j;
                    continue;
                }
            }
            replay(i++);
        }
        n = 0;
        nm = 0;
        if (appliedMode != desiredMode) {
            GL11.glMatrixMode(desiredMode);
            appliedMode = desiredMode;
        }
    }

    private static void replay(int i) {
        final int b = i * 16;
        switch (opT[i]) {
            case MODE:
                {
                    final int m = (int) opD[b];
                    if (m != appliedMode) {
                        GL11.glMatrixMode(m);
                        appliedMode = m;
                    }
                    break;
                }
            case PUSH:
                GL11.glPushMatrix();
                break;
            case POP:
                GL11.glPopMatrix();
                break;
            case LOADID:
                GL11.glLoadIdentity();
                break;
            case TRF:
                GL11.glTranslatef((float) opD[b], (float) opD[b + 1], (float) opD[b + 2]);
                break;
            case TRD:
                GL11.glTranslated(opD[b], opD[b + 1], opD[b + 2]);
                break;
            case ROF:
                GL11.glRotatef(
                        (float) opD[b], (float) opD[b + 1], (float) opD[b + 2], (float) opD[b + 3]);
                break;
            case ROD:
                GL11.glRotated(opD[b], opD[b + 1], opD[b + 2], opD[b + 3]);
                break;
            case SCF:
                GL11.glScalef((float) opD[b], (float) opD[b + 1], (float) opD[b + 2]);
                break;
            case SCD:
                GL11.glScaled(opD[b], opD[b + 1], opD[b + 2]);
                break;
            case ORTHO:
                GL11.glOrtho(opD[b], opD[b + 1], opD[b + 2], opD[b + 3], opD[b + 4], opD[b + 5]);
                break;
            case MULTF:
            case LOADF:
                {
                    fb.clear();
                    for (int k = 0; k < 16; k++) {
                        fb.put(k, (float) opD[b + k]);
                    }
                    fb.limit(16);
                    if (opT[i] == MULTF) {
                        GL11.glMultMatrix(fb);
                    } else {
                        GL11.glLoadMatrix(fb);
                    }
                    break;
                }
            default:
                {
                    db.clear();
                    for (int k = 0; k < 16; k++) {
                        db.put(k, opD[b + k]);
                    }
                    db.limit(16);
                    if (opT[i] == MULTD) {
                        GL11.glMultMatrix(db);
                    } else {
                        GL11.glLoadMatrix(db);
                    }
                }
        }
    }

    private static final BitSet stateLists = new BitSet(), matLists = new BitSet();
    private static int matCount;
    private static boolean matList, compExec;
    private static int stateCount;

    public static boolean compiling() {
        return compile;
    }

    public static void glNewList(int list, int mode) {
        if (mineS() && !compile) {
            if (any) {
                flushAll();
            }
            compExec = mode == 4865;
            if (compExec) {
                materializeAll();
            }
            GL11.glNewList(list, mode);
            compile = true;
            curList = list;
            hadState = mode == 4865;
            matList = false;
        } else {
            GL11.glNewList(list, mode);
        }
    }

    public static void glEndList() {
        GL11.glEndList();
        if (compile && Thread.currentThread() == owner) {
            compile = false;
            if (matList) {
                if (!matLists.get(curList)) {
                    matLists.set(curList);
                    matCount++;
                }
                if (compExec) {
                    invMode();
                }
            } else if (matLists.get(curList)) {
                matLists.clear(curList);
                matCount--;
            }
            if (hadState) {
                if (!stateLists.get(curList)) {
                    stateLists.set(curList);
                    stateCount++;
                }
                invAll();
            } else if (stateLists.get(curList)) {
                stateLists.clear(curList);
                stateCount--;
            }
        }
    }

    private static boolean beforeCall(boolean ml) {
        if (ml) {
            syncF();
        } else {
            sync();
        }
        return ml;
    }

    private static void afterCall(boolean ml, boolean st) {
        if (ml) {
            invMode();
        }
        if (st) {
            invAll();
        }
    }

    public static void glCallList(int list) {
        final boolean ml = beforeCall(matCount > 0 && matLists.get(list));
        GL11.glCallList(list);
        afterCall(ml, stateCount > 0 && stateLists.get(list));
    }

    public static void glCallLists(IntBuffer l) {
        final boolean ml = beforeCall(matCount > 0);
        GL11.glCallLists(l);
        afterCall(ml, stateCount > 0);
    }

    public static void glCallLists(ByteBuffer l) {
        final boolean ml = beforeCall(matCount > 0);
        GL11.glCallLists(l);
        afterCall(ml, stateCount > 0);
    }

    public static void glCallLists(ShortBuffer l) {
        final boolean ml = beforeCall(matCount > 0);
        GL11.glCallLists(l);
        afterCall(ml, stateCount > 0);
    }

    private static int bS = -1,
            bD,
            bSA,
            bDA,
            aF = -1,
            dM = -1,
            dF = -1,
            cF = -1,
            sM = -1,
            cMask = -1,
            cmF = -1,
            cmM,
            prog = -1,
            abuf = -1;
    private static float aR, poF = Float.NaN, poU, lw = Float.NaN;
    private static final float[] fog = new float[6];

    static {
        Arrays.fill(fog, Float.NaN);
    }

    private static boolean direct0() {
        if (!mineS()) {
            return true;
        }
        if (compile) {
            hadState = true;
            return true;
        }
        return false;
    }

    public static void glBlendFunc(int s, int d) {
        if (direct0()) {
            GL11.glBlendFunc(s, d);
        } else if (s != bS || d != bD || s != bSA || d != bDA) {
            GL11.glBlendFunc(s, d);
            bS = bSA = s;
            bD = bDA = d;
        }
    }

    private static void blendSep(int s, int d, int sa, int da) {
        if (s != bS || d != bD || sa != bSA || da != bDA) {
            bS = s;
            bD = d;
            bSA = sa;
            bDA = da;
            GL14.glBlendFuncSeparate(s, d, sa, da);
        }
    }

    public static void glBlendFuncSeparate(int s, int d, int sa, int da) {
        if (direct0()) {
            GL14.glBlendFuncSeparate(s, d, sa, da);
        } else {
            blendSep(s, d, sa, da);
        }
    }

    public static void glBlendFuncSeparateEXT(int s, int d, int sa, int da) {
        if (direct0()) {
            EXTBlendFuncSeparate.glBlendFuncSeparateEXT(s, d, sa, da);
        } else if (s != bS || d != bD || sa != bSA || da != bDA) {
            bS = s;
            bD = d;
            bSA = sa;
            bDA = da;
            EXTBlendFuncSeparate.glBlendFuncSeparateEXT(s, d, sa, da);
        }
    }

    public static void glAlphaFunc(int f, float r) {
        if (direct0()) {
            GL11.glAlphaFunc(f, r);
        } else if (f != aF || r != aR) {
            GL11.glAlphaFunc(f, r);
            aF = f;
            aR = r;
        }
    }

    public static void glDepthMask(boolean m) {
        final int v = m ? 1 : 0;
        if (direct0()) {
            GL11.glDepthMask(m);
        } else if (v != dM) {
            GL11.glDepthMask(m);
            dM = v;
        }
    }

    public static void glDepthFunc(int f) {
        if (direct0()) {
            GL11.glDepthFunc(f);
        } else if (f != dF) {
            GL11.glDepthFunc(f);
            dF = f;
        }
    }

    public static void glCullFace(int f) {
        if (direct0()) {
            GL11.glCullFace(f);
        } else if (f != cF) {
            GL11.glCullFace(f);
            cF = f;
        }
    }

    public static void glShadeModel(int f) {
        if (direct0()) {
            GL11.glShadeModel(f);
        } else if (f != sM) {
            GL11.glShadeModel(f);
            sM = f;
        }
    }

    public static void glColorMask(boolean r, boolean g, boolean b, boolean a) {
        final int v = (r ? 1 : 0) | (g ? 2 : 0) | (b ? 4 : 0) | (a ? 8 : 0);
        if (direct0()) {
            GL11.glColorMask(r, g, b, a);
        } else if (v != cMask) {
            GL11.glColorMask(r, g, b, a);
            cMask = v;
        }
    }

    public static void glPolygonOffset(float f, float u) {
        if (direct0()) {
            GL11.glPolygonOffset(f, u);
        } else if (f != poF || u != poU) {
            GL11.glPolygonOffset(f, u);
            poF = f;
            poU = u;
        }
    }

    public static void glLineWidth(float w) {
        if (direct0()) {
            GL11.glLineWidth(w);
        } else if (w != lw) {
            GL11.glLineWidth(w);
            lw = w;
        }
    }

    public static void glColorMaterial(int f, int m) {
        if (direct0()) {
            GL11.glColorMaterial(f, m);
        } else if (f != cmF || m != cmM) {
            GL11.glColorMaterial(f, m);
            cmF = f;
            cmM = m;
        }
    }

    public static void glFogf(int p, float v) {
        final int i = p - 2913;
        if (direct0() || i < 0 || i > 5) {
            GL11.glFogf(p, v);
        } else if (v != fog[i]) {
            GL11.glFogf(p, v);
            fog[i] = v;
        }
    }

    public static void glFogi(int p, int v) {
        final int i = p - 2913;
        if (direct0() || i < 0 || i > 5) {
            GL11.glFogi(p, v);
        } else if ((float) v != fog[i]) {
            GL11.glFogi(p, v);
            fog[i] = v;
        }
    }

    public static void glUseProgram(int p) {
        if (direct0()) {
            GL20.glUseProgram(p);
        } else if (p != prog) {
            GL20.glUseProgram(p);
            prog = p;
        }
    }

    public static void glUseProgramObjectARB(int p) {
        if (direct0()) {
            ARBShaderObjects.glUseProgramObjectARB(p);
        } else if (p != prog) {
            ARBShaderObjects.glUseProgramObjectARB(p);
            prog = p;
        }
    }

    private static final int[] eb = new int[4096];

    static {
        Arrays.fill(eb, -1);
    }

    private static int gslot(int t) {
        return -1;
    }

    private static boolean sameBind(int t, int b) {
        if (t == 34963) {
            final int v = vao;
            if (v < 0 || v >= eb.length) {
                return false;
            }
            if (eb[v] == b) {
                return true;
            }
            eb[v] = b;
            return false;
        }
        return false;
    }

    public static void glBindBuffer(int t, int b) {
        if (direct0()) {
            invBase(t);
            GL15.glBindBuffer(t, b);
        } else if (t != 34962) {
            if (!sameBind(t, b)) {
                invBase(t);
                GL15.glBindBuffer(t, b);
            }
        } else if (b != abuf) {
            GL15.glBindBuffer(t, b);
            abuf = b;
        }
    }

    public static void glBindBufferARB(int t, int b) {
        if (direct0() || t != 34962) {
            invBase(t);
            if (t == 34963) {
                if (vao >= 0 && vao < eb.length) {
                    eb[vao] = -1;
                }
            }
            ARBVertexBufferObject.glBindBufferARB(t, b);
        } else if (b != abuf) {
            ARBVertexBufferObject.glBindBufferARB(t, b);
            abuf = b;
        }
    }

    private static boolean direct1() {
        if (!mine()) {
            return true;
        }
        if (compile) {
            hadState = true;
            return true;
        }
        return false;
    }

    private static int vao = -1;
    private static final int[] bbase = new int[64];

    static {
        Arrays.fill(bbase, -1);
    }

    public static void glBindVertexArray(int a) {
        if (direct1()) {
            GL30.glBindVertexArray(a);
        } else if (a != vao) {
            GL30.glBindVertexArray(a);
            vao = a;
        }
    }

    private static int fbDraw = -1, fbRead = -1;

    public static void fbForget() {
        fbDraw = fbRead = -1;
    }

    public static void glBindFramebuffer(int t, int f) {
        if (direct1()) {
            fbDraw = fbRead = -1;
            GL30.glBindFramebuffer(t, f);
            return;
        }
        if (t == 36160) {
            if (fbDraw == f && fbRead == f) {
                return;
            }
            fbDraw = fbRead = f;
        } else if (t == 36009) {
            if (fbDraw == f) {
                return;
            }
            fbDraw = f;
        } else if (t == 36008) {
            if (fbRead == f) {
                return;
            }
            fbRead = f;
        }
        GL30.glBindFramebuffer(t, f);
    }

    public static void glDeleteFramebuffers(int f) {
        fbDraw = fbRead = -1;
        GL30.glDeleteFramebuffers(f);
    }

    public static void glDeleteFramebuffers(IntBuffer b) {
        fbDraw = fbRead = -1;
        GL30.glDeleteFramebuffers(b);
    }

    private static int baseSlot(int t) {
        return t == 35345 ? 0 : t == 37074 ? 1 : -1;
    }

    private static void invBase(int t) {
        final int s = baseSlot(t);
        if (s >= 0 && Thread.currentThread() == owner) {
            Arrays.fill(bbase, s * 32, s * 32 + 32, -1);
        }
    }

    public static void glBindBufferBase(int t, int i, int b) {
        final int s = baseSlot(t);
        if (direct1() || s < 0 || i < 0 || i >= 32) {
            GL30.glBindBufferBase(t, i, b);
        } else if (bbase[s * 32 + i] != b) {
            GL30.glBindBufferBase(t, i, b);
            bbase[s * 32 + i] = b;
        }
    }

    private static final int US = 4096;
    private static final long[] uk = new long[US];
    private static final int[] ug = new int[US], ub = new int[US * 16];
    private static final byte[] uKind = new byte[US], uLen = new byte[US];
    private static final int[] tu = new int[16];
    private static int ugen = 1;

    private static boolean same(int loc, int kind, int len) {
        final int p = prog;
        if (p < 0) {
            return false;
        }
        final long key = (long) p << 32 | loc & 0xFFFFFFFFL;
        final int h = (int) (key * 0x9E3779B97F4A7C15L >>> 52);
        int slot = h;
        for (int i = 0; i < 8; i++) {
            final int sl = h + i & US - 1;
            if (ug[sl] != ugen) {
                slot = sl;
                break;
            }
            if (uk[sl] == key) {
                slot = sl;
                if (uKind[sl] == kind && uLen[sl] == len) {
                    boolean eq = true;
                    for (int j = 0; j < len; j++) {
                        if (ub[sl * 16 + j] != tu[j]) {
                            eq = false;
                            break;
                        }
                    }
                    if (eq) {
                        return true;
                    }
                }
                break;
            }
        }
        ug[slot] = ugen;
        uk[slot] = key;
        uKind[slot] = (byte) kind;
        uLen[slot] = (byte) len;
        System.arraycopy(tu, 0, ub, slot * 16, len);
        return false;
    }

    private static int f(float v) {
        return Float.floatToRawIntBits(v);
    }

    public static void glUniform1i(int l, int v) {
        tu[0] = v;
        if (direct1() || !same(l, 1, 1)) {
            GL20.glUniform1i(l, v);
        }
    }

    public static void glUniform2i(int l, int a, int b) {
        tu[0] = a;
        tu[1] = b;
        if (direct1() || !same(l, 2, 2)) {
            GL20.glUniform2i(l, a, b);
        }
    }

    public static void glUniform3i(int l, int a, int b, int c) {
        tu[0] = a;
        tu[1] = b;
        tu[2] = c;
        if (direct1() || !same(l, 3, 3)) {
            GL20.glUniform3i(l, a, b, c);
        }
    }

    public static void glUniform1ui(int l, int v) {
        tu[0] = v;
        if (direct1() || !same(l, 4, 1)) {
            GL30.glUniform1ui(l, v);
        }
    }

    public static void glUniform1f(int l, float a) {
        tu[0] = f(a);
        if (direct1() || !same(l, 5, 1)) {
            GL20.glUniform1f(l, a);
        }
    }

    public static void glUniform2f(int l, float a, float b) {
        tu[0] = f(a);
        tu[1] = f(b);
        if (direct1() || !same(l, 6, 2)) {
            GL20.glUniform2f(l, a, b);
        }
    }

    public static void glUniform3f(int l, float a, float b, float c) {
        tu[0] = f(a);
        tu[1] = f(b);
        tu[2] = f(c);
        if (direct1() || !same(l, 7, 3)) {
            GL20.glUniform3f(l, a, b, c);
        }
    }

    public static void glUniform4f(int l, float a, float b, float c, float d) {
        tu[0] = f(a);
        tu[1] = f(b);
        tu[2] = f(c);
        tu[3] = f(d);
        if (direct1() || !same(l, 8, 4)) {
            GL20.glUniform4f(l, a, b, c, d);
        }
    }

    private static boolean buf(int l, int kind, FloatBuffer b, int len) {
        if (b.remaining() != len || direct1()) {
            return false;
        }
        final int p = b.position();
        for (int i = 0; i < len; i++) {
            tu[i] = f(b.get(p + i));
        }
        return same(l, kind, len);
    }

    public static void glUniform3(int l, FloatBuffer b) {
        if (!buf(l, 9, b, 3)) {
            GL20.glUniform3(l, b);
        }
    }

    public static void glUniform4(int l, FloatBuffer b) {
        if (!buf(l, 10, b, 4)) {
            GL20.glUniform4(l, b);
        }
    }

    public static void glUniformMatrix4(int l, boolean t, FloatBuffer b) {
        if (!buf(l, t ? 11 : 12, b, 16)) {
            GL20.glUniformMatrix4(l, t, b);
        }
    }

    private static int vx, vy, vw, vh;
    private static boolean vk;

    public static void glViewport(int x, int y, int w, int h) {
        if (direct0()) {
            GL11.glViewport(x, y, w, h);
        } else if (!vk || x != vx || y != vy || w != vw || h != vh) {
            GL11.glViewport(x, y, w, h);
            vx = x;
            vy = y;
            vw = w;
            vh = h;
            vk = true;
        }
    }

    public static boolean viewport(IntBuffer b) {
        if (!vk || Thread.currentThread() != owner || compile || b.remaining() < 4) {
            return false;
        }
        final int p = b.position();
        b.put(p, vx);
        b.put(p + 1, vy);
        b.put(p + 2, vw);
        b.put(p + 3, vh);
        return true;
    }

    public static int arrayBuffer() {
        return Thread.currentThread() == owner && !compile ? abuf : -1;
    }

    public static void invFilters() {
        if (Thread.currentThread() == owner) {
            bS = aF = dM = dF = cF = sM = cMask = cmF = prog = abuf = vao = fbDraw = fbRead = -1;
            ugen++;
            Arrays.fill(bbase, -1);
            Arrays.fill(eb, -1);
            vk = false;
            poF = lw = Float.NaN;
            Arrays.fill(fog, Float.NaN);
        }
    }

    private static void flushAll() {
        flushCaps();
        if (n > 0 || appliedMode != desiredMode) {
            flushMatrix();
        }
        flushTex();
        any = false;
    }

    public static void sync() {
        if (dev.apex.mc.FramePasses.pending()) {
            dev.apex.mc.FramePasses.settleScreen();
        }
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (any && Thread.currentThread() == owner && !compile) {
            flushAll();
        }
    }

    public static void syncM() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (any && Thread.currentThread() == owner && !compile) {
            if (n > 0 || appliedMode != desiredMode) {
                flushMatrix();
            }
            any = nd > 0 || nu > 0 || texDirty != 0 || appUnit != pendUnit;
        }
    }

    public static void syncU() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (any && Thread.currentThread() == owner && !compile) {
            flushTex();
            any = nd > 0 || n > 0 || appliedMode != desiredMode;
        }
    }

    public static void invAll() {
        if (LazyDraw.n != 0) {
            LazyDraw.flush();
        }
        if (Thread.currentThread() == owner) {
            curGen++;
            appUnit = -1;
            appliedMode = -1;
            Arrays.fill(appTex, -1);
            invFilters();
        }
    }
}
