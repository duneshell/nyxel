package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.model.ModelBatch;
import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL11;

public final class MatrixMirror {
    private MatrixMirror() {}

    private static final int MODELVIEW = 5888, PROJECTION = 5889, TEXTURE = 5890;

    private static final class Stk {
        final String name;
        final float[][] m;
        final int every;
        int sp, reads, strikes;
        boolean known, broken;

        Stk(String name, int depth, int every) {
            this.name = name;
            this.m = new float[depth][16];
            this.every = every;
        }

        float[] top() {
            return m[sp];
        }
    }

    private static final Stk MV = new Stk("modelview", 40, 32768),
            PJ = new Stk("projection", 8, 16384),
            TX = new Stk("texture", 10, 32768);
    private static int mode = MODELVIEW;
    private static final float[] tmp = new float[16];
    private static boolean perspectiveSeen;

    public static int ops;

    public static int net;

    public static int mode() {
        return mode;
    }

    private static Stk stk() {
        if (mode == MODELVIEW) {
            return MV;
        }
        if (mode == PROJECTION) {
            return PJ;
        }
        if (mode == TEXTURE && LegionState.unit == 0) {
            return TX;
        }
        return null;
    }

    private static Stk track() {
        final Stk k = stk();
        if (k == null || !k.known) {
            return null;
        }
        if (StreamVbo.compileDepth > 0) {
            k.known = false;
            return null;
        }
        return k;
    }

    public static void matrixMode(int m) {
        ops++;
        mode = m;
    }

    public static void loadIdentity() {
        ops++;
        final Stk k = stk();
        if (k == null || k.broken || (k == PJ && !perspectiveSeen)) {
            return;
        }
        if (StreamVbo.compileDepth > 0) {
            k.known = false;
            return;
        }
        if (!k.known) {
            k.sp = 0;
            k.known = true;
        }
        final float[] m = k.top();
        for (int i = 0; i < 16; i++) {
            m[i] = 0.0F;
        }
        m[0] = m[5] = m[10] = m[15] = 1.0F;
    }

    public static void push() {
        ops++;
        net++;
        if (ModelBatch.active()) {
            return;
        }
        final Stk k = track();
        if (k == null) {
            return;
        }
        if (k.sp + 1 >= k.m.length) {
            k.known = false;
            return;
        }
        System.arraycopy(k.m[k.sp], 0, k.m[k.sp + 1], 0, 16);
        k.sp++;
    }

    public static void pop() {
        ops++;
        net--;
        if (ModelBatch.active()) {
            return;
        }
        final Stk k = track();
        if (k == null) {
            return;
        }
        if (k.sp == 0) {
            k.known = false;
            return;
        }
        k.sp--;
    }

    public static void translate(float x, float y, float z, boolean batchable) {
        ops++;
        if (batchable && ModelBatch.active()) {
            return;
        }
        final Stk k = track();
        if (k == null) {
            return;
        }
        final float[] m = k.top();
        m[12] += m[0] * x + m[4] * y + m[8] * z;
        m[13] += m[1] * x + m[5] * y + m[9] * z;
        m[14] += m[2] * x + m[6] * y + m[10] * z;
        m[15] += m[3] * x + m[7] * y + m[11] * z;
    }

    public static void scale(float x, float y, float z, boolean batchable) {
        ops++;
        if (batchable && ModelBatch.active()) {
            return;
        }
        final Stk k = track();
        if (k == null) {
            return;
        }
        final float[] m = k.top();
        for (int i = 0; i < 4; i++) {
            m[i] *= x;
            m[4 + i] *= y;
            m[8 + i] *= z;
        }
    }

    public static void rotate(float angle, float x, float y, float z) {
        ops++;
        if (ModelBatch.active()) {
            return;
        }
        final Stk k = track();
        if (k == null) {
            return;
        }
        final float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (!(len > 0.0F)) {
            k.known = false;
            return;
        }
        x /= len;
        y /= len;
        z /= len;
        final double rad = Math.toRadians(angle);
        final float c = (float) Math.cos(rad), s = (float) Math.sin(rad), t = 1.0F - c;
        final float r00 = x * x * t + c, r01 = x * y * t - z * s, r02 = x * z * t + y * s;
        final float r10 = y * x * t + z * s, r11 = y * y * t + c, r12 = y * z * t - x * s;
        final float r20 = z * x * t - y * s, r21 = z * y * t + x * s, r22 = z * z * t + c;
        final float[] m = k.top();
        for (int i = 0; i < 4; i++) {
            final float a = m[i], b = m[4 + i], d = m[8 + i];
            m[i] = a * r00 + b * r10 + d * r20;
            m[4 + i] = a * r01 + b * r11 + d * r21;
            m[8 + i] = a * r02 + b * r12 + d * r22;
        }
    }

    private static void mul(Stk k, float[] b) {
        final float[] m = k.top();
        final float[] o = tmp;
        for (int j = 0; j < 4; j++) {
            final float b0 = b[j * 4], b1 = b[j * 4 + 1], b2 = b[j * 4 + 2], b3 = b[j * 4 + 3];
            for (int i = 0; i < 4; i++) {
                o[j * 4 + i] = m[i] * b0 + m[4 + i] * b1 + m[8 + i] * b2 + m[12 + i] * b3;
            }
        }
        System.arraycopy(o, 0, m, 0, 16);
    }

    private static final float[] arg = new float[16];

    public static void mult(FloatBuffer f) {
        ops++;
        final Stk k = track();
        if (k == null) {
            return;
        }
        if (f == null || f.remaining() < 16) {
            k.known = false;
            return;
        }
        final int p = f.position();
        for (int i = 0; i < 16; i++) {
            arg[i] = f.get(p + i);
        }
        mul(k, arg);
    }

    public static void ortho(double l, double r, double b, double t, double n, double f) {
        ops++;
        final Stk k = track();
        if (k == null) {
            return;
        }
        final float[] a = arg;
        for (int i = 0; i < 16; i++) {
            a[i] = 0.0F;
        }
        a[0] = (float) (2.0 / (r - l));
        a[5] = (float) (2.0 / (t - b));
        a[10] = (float) (-2.0 / (f - n));
        a[12] = (float) (-(r + l) / (r - l));
        a[13] = (float) (-(t + b) / (t - b));
        a[14] = (float) (-(f + n) / (f - n));
        a[15] = 1.0F;
        mul(k, a);
    }

    public static void perspective(float fovy, float aspect, float zNear, float zFar) {
        perspectiveSeen = true;
        ops++;
        final Stk k = track();
        if (k == null) {
            return;
        }
        final float radians = (float) (fovy / 2 * Math.PI / 180);
        final float deltaZ = zFar - zNear;
        final float sine = (float) Math.sin(radians);
        if (deltaZ == 0 || sine == 0 || aspect == 0) {
            return;
        }
        final float cotangent = (float) Math.cos(radians) / sine;
        final float[] a = arg;
        for (int i = 0; i < 16; i++) {
            a[i] = 0.0F;
        }
        a[0] = cotangent / aspect;
        a[5] = cotangent;
        a[10] = -(zFar + zNear) / deltaZ;
        a[11] = -1.0F;
        a[14] = -2 * zNear * zFar / deltaZ;
        mul(k, a);
    }

    public static void modelview(FloatBuffer out) {
        read(MV, 2982, out);
    }

    public static boolean peekModelview(float[] out) {
        if ((MV.broken || !MV.known) || StreamVbo.compileDepth > 0) {
            return false;
        }
        System.arraycopy(MV.top(), 0, out, 0, 16);
        return true;
    }

    public static void projection(FloatBuffer out) {
        read(PJ, 2983, out);
    }

    public static void texture(FloatBuffer out) {
        read(TX, 2984, out);
    }

    private static boolean read(Stk k, int pname, FloatBuffer out) {
        out.clear();
        if ((k.broken || !k.known) || StreamVbo.compileDepth > 0 || (k == PJ && !perspectiveSeen)) {
            GL11.glGetFloat(pname, out);
            out.clear();
            return false;
        }
        final float[] m = k.top();
        if (++k.reads <= 16 || k.reads % k.every == 0) {
            GL11.glGetFloat(pname, out);
            out.clear();
            for (int i = 0; i < 16; i++) {
                final float g = out.get(i);
                if (Math.abs(g - m[i]) > 1.0e-3F * (1.0F + Math.abs(g))) {
                    k.known = false;
                    if (++k.strikes >= 3) {
                        k.broken = true;
                        Apex.LOG.warn(
                                "Matrix mirror switched off for the {} matrix: the driver's matrix differs from the "
                                        + "tracked one (raw GL matrix calls outside GlStateManager)",
                                k.name);
                    }
                    break;
                }
            }
            return false;
        }
        out.put(m, 0, 16);
        out.clear();
        return true;
    }
}
