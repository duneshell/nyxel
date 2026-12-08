package dev.apex.misc;

import dev.apex.Apex;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.locks.ReentrantLock;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL43C;

public final class HitchShadow {
    private HitchShadow() {}

    public static final ReentrantLock MODEL_LOCK = new ReentrantLock();

    static final class Parts {
        byte[] verts = new byte[0];
        int vcount;
        int batches;
        int[] bFirst = new int[16], bCount = new int[16], bTex = new int[16];
        boolean[] bMask = new boolean[16];
        int n;
        int[] pFirst = new int[256], pVerts = new int[256], pLeft = new int[256];
        float[] pVel = new float[256 * 3], pGrav = new float[256], pFloor = new float[256];
        double[] sPos = new double[256 * 3],
                sPrev = new double[256 * 3],
                sVel = new double[256 * 3],
                s0 = new double[256 * 3];
        int[] sTick = new int[256];
        double[] pCx = new double[256], pCy = new double[256], pCz = new double[256];
        boolean[] pGround = new boolean[256];
        float td;
        boolean valid;
        byte[] lv = new byte[0];
        int lvc, lnb;
        int[] lFirst = new int[16], lCount = new int[16], lTex = new int[16];
        boolean[] lMask = new boolean[16];
    }

    private static Parts litParts;
    public static volatile boolean litOn;

    public static void litBegin() {
        litOn = false;
        if (Hitchless.layerPass()) {
            return;
        }
        final Parts p = Hitchless.shadowParts();
        litParts = p;
        if (p != null) {
            p.lvc = 0;
            p.lnb = 0;
            litOn = true;
        }
    }

    public static void litEnd() {
        litOn = false;
        litParts = null;
    }

    public static void litBatch(com.mojang.blaze3d.vertex.BufferBuilder wr) {
        final Parts p = litParts;
        if (!litOn || p == null) {
            return;
        }
        try {
            final int count = wr.getVertexCount();
            if (wr.getFormat().getVertexSize() != 28
                    || count == 0
                    || p.lnb == p.lFirst.length
                    || wr.getDrawMode() != 7) {
                return;
            }
            final int bytes = count * 28;
            if (p.lv.length < (p.lvc + count) * 28) {
                p.lv = java.util.Arrays.copyOf(p.lv, Math.max((p.lvc + count) * 28 * 2, 1 << 14));
            }
            final ByteBuffer b = wr.getBuffer().duplicate();
            b.position(0).limit(bytes);
            b.get(p.lv, p.lvc * 28, bytes);
            final int k = p.lnb++;
            p.lFirst[k] = p.lvc;
            p.lCount[k] = count;
            p.lTex[k] = LegionState.tex0;
            p.lMask[k] = LegionState.depthMask;
            p.lvc += count;
        } catch (Throwable t) {
            litOn = false;
        }
    }

    private static Parts building;
    private static int before;
    private static boolean on;

    public static void particlesBegin(float td) {
        on = false;
        if (Hitchless.layerPass()) {
            return;
        }
        final Parts p = Hitchless.shadowParts();
        building = p;
        if (p == null) {
            return;
        }
        p.valid = false;
        p.vcount = 0;
        p.batches = 0;
        p.n = 0;
        p.td = td;
        on = true;
    }

    public static void particleBefore(com.mojang.blaze3d.vertex.BufferBuilder wr) {
        if (on) {
            before = wr.getVertexCount();
        }
    }

    public static void particleAfter(
            net.minecraft.client.entity.particle.Particle fx,
            com.mojang.blaze3d.vertex.BufferBuilder wr) {
        if (!on) {
            return;
        }
        final Parts p = building;
        final int added = wr.getVertexCount() - before;
        if (added <= 0) {
            return;
        }
        if (p.n == p.pFirst.length) {
            final int c = p.n * 2;
            p.pFirst = java.util.Arrays.copyOf(p.pFirst, c);
            p.pVerts = java.util.Arrays.copyOf(p.pVerts, c);
            p.pLeft = java.util.Arrays.copyOf(p.pLeft, c);
            p.pVel = java.util.Arrays.copyOf(p.pVel, c * 3);
            p.pGrav = java.util.Arrays.copyOf(p.pGrav, c);
            p.pGround = java.util.Arrays.copyOf(p.pGround, c);
            p.pFloor = java.util.Arrays.copyOf(p.pFloor, c);
            p.sPos = java.util.Arrays.copyOf(p.sPos, c * 3);
            p.sPrev = java.util.Arrays.copyOf(p.sPrev, c * 3);
            p.sVel = java.util.Arrays.copyOf(p.sVel, c * 3);
            p.s0 = java.util.Arrays.copyOf(p.s0, c * 3);
            p.sTick = java.util.Arrays.copyOf(p.sTick, c);
            p.pCx = java.util.Arrays.copyOf(p.pCx, c);
            p.pCy = java.util.Arrays.copyOf(p.pCy, c);
            p.pCz = java.util.Arrays.copyOf(p.pCz, c);
        }
        final int i = p.n++;
        p.pFirst[i] = p.vcount + before;
        p.pVerts[i] = added;
        p.pVel[i * 3] = (float) fx.velocityX;
        p.pVel[i * 3 + 1] = (float) fx.velocityY;
        p.pVel[i * 3 + 2] = (float) fx.velocityZ;
        p.pGrav[i] = ((dev.apex.mixin.ParticleShadowAccessor) fx).nyxel$gravity();
        p.pGround[i] = fx.onGround;
        p.pFloor[i] = Float.NaN;
        final int j = i * 3;
        p.sTick[i] = 0;
        p.pCx[i] = Double.NaN;
        p.sPos[j] = p.sPos[j + 1] = p.sPos[j + 2] = 0.0;
        p.sPrev[j] = -p.pVel[j] / 0.98;
        p.sPrev[j + 1] = fx.onGround ? 0.0 : -p.pVel[j + 1] / 0.98;
        p.sPrev[j + 2] = -p.pVel[j + 2] / 0.98;
        p.s0[j] = p.sPrev[j];
        p.s0[j + 1] = p.sPrev[j + 1];
        p.s0[j + 2] = p.sPrev[j + 2];
        p.sVel[j] = p.pVel[j];
        p.sVel[j + 1] = p.pVel[j + 1];
        p.sVel[j + 2] = p.pVel[j + 2];
        p.pLeft[i] =
                ((dev.apex.mixin.ParticleShadowAccessor) fx).nyxel$lifetime()
                        - ((dev.apex.mixin.ParticleShadowAccessor) fx).nyxel$age();
    }

    public static void batchEnd(com.mojang.blaze3d.vertex.BufferBuilder wr) {
        if (!on) {
            return;
        }
        final Parts p = building;
        try {
            final int vs = wr.getFormat().getVertexSize();
            final int count = wr.getVertexCount();
            if (vs != 28 || count == 0 || p.batches == p.bFirst.length) {
                int keep = p.n;
                while (keep > 0 && p.pFirst[keep - 1] >= p.vcount) {
                    keep--;
                }
                p.n = keep;
                return;
            }
            final int bytes = count * 28;
            if (p.verts.length < (p.vcount + count) * 28) {
                p.verts =
                        java.util.Arrays.copyOf(
                                p.verts, Math.max((p.vcount + count) * 28 * 2, 1 << 16));
            }
            final ByteBuffer b = wr.getBuffer().duplicate();
            b.position(0).limit(bytes);
            b.get(p.verts, p.vcount * 28, bytes);
            final int k = p.batches++;
            p.bFirst[k] = p.vcount;
            p.bCount[k] = count;
            p.bTex[k] = LegionState.tex0;
            p.bMask[k] = LegionState.depthMask;
            p.vcount += count;
            p.valid = true;
        } catch (Throwable t) {
            on = false;
            p.valid = false;
        }
    }

    public static void particlesEnd() {
        on = false;
        building = null;
    }

    static final class Extras {
        byte[] v = new byte[32 * 256];
        int vc, nb;
        int[] bFirst = new int[16],
                bCount = new int[16],
                bTex = new int[16],
                bMode = new int[16],
                bSrc = new int[16],
                bDst = new int[16],
                bAtt = new int[16];
        boolean[] bBlend = new boolean[16], bMask = new boolean[16];
        long t;
        float capB;
    }

    private static float mse(Extras a, Extras b, float turn) {
        final ByteBuffer x = ByteBuffer.wrap(a.v).order(ByteOrder.nativeOrder()),
                y = ByteBuffer.wrap(b.v).order(ByteOrder.nativeOrder());
        final double r = Math.toRadians(turn), c = Math.cos(r), s = Math.sin(r);
        double e = 0.0;
        int n = 0;
        for (int i = 0; i < a.vc; i += 7) {
            final int o = i * 32;
            final double bx = y.getFloat(o), bz = y.getFloat(o + 8);
            final double dx = x.getFloat(o) - (c * bx + s * bz),
                    dy = x.getFloat(o + 4) - y.getFloat(o + 4),
                    dz = x.getFloat(o + 8) - (-s * bx + c * bz);
            e += dx * dx + dy * dy + dz * dz;
            n++;
        }
        return n == 0 ? Float.MAX_VALUE : (float) (e / n);
    }

    private static boolean same(Extras a, Extras b) {
        if (a.vc != b.vc || a.nb != b.nb) {
            return false;
        }
        for (int k = 0; k < a.nb; k++) {
            if (a.bCount[k] != b.bCount[k] || a.bTex[k] != b.bTex[k]) {
                return false;
            }
        }
        return true;
    }

    static Extras animated(Tableau.Shadow s, long now) {
        final Extras last = s.extras;
        if (last == null || s.ring == null) {
            return last;
        }
        if (s.period == 0L) {
            s.period = -1L;
            float best = Float.MAX_VALUE;
            Extras bestE = null;
            for (Extras e : s.ring) {
                if (e == null
                        || e == last
                        || e.t >= last.t
                        || last.t - e.t < 120_000_000L
                        || !same(last, e)) {
                    continue;
                }
                final float err = mse(last, e, last.capB - e.capB);
                if (err < best) {
                    best = err;
                    bestE = e;
                }
            }
            if (bestE != null && best < 1.0e-5F) {
                float moved = 0.0F;
                for (Extras e : s.ring) {
                    if (e != null && e.t > bestE.t && e.t < last.t && same(last, e)) {
                        moved = Math.max(moved, mse(last, e, last.capB - e.capB));
                    }
                }
                if (moved > 1.0e-4F) {
                    s.period = last.t - bestE.t;
                }
            }
        }
        if (s.period <= 0L || now <= last.t) {
            return last;
        }
        final long target = last.t - s.period + (now - last.t) % s.period;
        Extras a = null, b = null;
        for (Extras e : s.ring) {
            if (e == null || !same(last, e)) {
                continue;
            }
            if (e.t <= target && (a == null || e.t > a.t)) {
                a = e;
            }
            if (e.t >= target && (b == null || e.t < b.t)) {
                b = e;
            }
        }
        if (a == null || b == null) {
            return last;
        }
        final Extras out = new Extras();
        out.v = last.v.clone();
        out.vc = last.vc;
        out.nb = last.nb;
        out.bFirst = last.bFirst;
        out.bCount = last.bCount;
        out.bTex = last.bTex;
        out.bMode = last.bMode;
        out.bSrc = last.bSrc;
        out.bDst = last.bDst;
        out.bAtt = last.bAtt;
        out.bBlend = last.bBlend;
        out.bMask = last.bMask;
        out.t = last.t;
        out.capB = last.capB;
        final float w = b.t == a.t ? 0.0F : (float) (target - a.t) / (float) (b.t - a.t);
        final ByteBuffer A0 = ByteBuffer.wrap(a.v).order(ByteOrder.nativeOrder()),
                B0 = ByteBuffer.wrap(b.v).order(ByteOrder.nativeOrder()),
                O = ByteBuffer.wrap(out.v).order(ByteOrder.nativeOrder());
        final double ra = Math.toRadians(last.capB - a.capB),
                rb = Math.toRadians(last.capB - b.capB);
        final double ca = Math.cos(ra), sa = Math.sin(ra), cb = Math.cos(rb), sb = Math.sin(rb);
        for (int i = 0; i < out.vc; i++) {
            final int o = i * 32;
            final double ax = A0.getFloat(o),
                    az = A0.getFloat(o + 8),
                    bx = B0.getFloat(o),
                    bz = B0.getFloat(o + 8);
            final double x0 = ca * ax + sa * az,
                    z0 = -sa * ax + ca * az,
                    x1 = cb * bx + sb * bz,
                    z1 = -sb * bx + cb * bz;
            O.putFloat(o, (float) (x0 + (x1 - x0) * w));
            O.putFloat(o + 4, A0.getFloat(o + 4) + (B0.getFloat(o + 4) - A0.getFloat(o + 4)) * w);
            O.putFloat(o + 8, (float) (z0 + (z1 - z0) * w));
        }
        return out;
    }

    private static Extras cur;

    private static int rgba(float r, float g, float b, float a) {
        final int R = Math.round(Math.max(0.0F, Math.min(1.0F, r)) * 255.0F),
                G = Math.round(Math.max(0.0F, Math.min(1.0F, g)) * 255.0F),
                B = Math.round(Math.max(0.0F, Math.min(1.0F, b)) * 255.0F),
                A = Math.round(Math.max(0.0F, Math.min(1.0F, a)) * 255.0F);
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                ? R | G << 8 | B << 16 | A << 24
                : R << 24 | G << 16 | B << 8 | A;
    }

    private static final float[] INV = new float[12], A = new float[12];
    private static final FloatBuffer MVB =
            ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();

    static void extrasBegin(float[] capInv) {
        cur = new Extras();
        System.arraycopy(capInv, 0, INV, 0, 12);
    }

    static Extras extrasTake() {
        final Extras e = cur;
        cur = null;
        return e == null || e.nb == 0 ? null : e;
    }

    static void extrasEnd() {
        cur = null;
    }

    private static void toOrigin() {
        MatrixMirror.modelview(MVB);
        final float[] m = new float[12];
        for (int c = 0; c < 4; c++) {
            m[c * 3] = MVB.get(c * 4);
            m[c * 3 + 1] = MVB.get(c * 4 + 1);
            m[c * 3 + 2] = MVB.get(c * 4 + 2);
        }
        MVB.clear();
        mul(INV, m, 0, A);
    }

    private static boolean batch(int mode, int count) {
        final Extras e = cur;
        if (e == null || e.nb == e.bFirst.length || e.vc + count > 1 << 16) {
            return false;
        }
        if (e.v.length < (e.vc + count) * 32) {
            e.v = java.util.Arrays.copyOf(e.v, Math.max(e.v.length * 2, (e.vc + count) * 32));
        }
        final int k = e.nb++;
        e.bFirst[k] = e.vc;
        e.bCount[k] = count;
        e.bTex[k] = LegionState.tex0On ? LegionState.tex0 : 0;
        e.bMode[k] = mode;
        e.bBlend[k] = LegionState.blend;
        e.bSrc[k] = LegionState.blendSrc;
        e.bDst[k] = LegionState.blendDst;
        e.bMask[k] = LegionState.depthMask;
        e.bAtt[k] = Legion.attach;
        return true;
    }

    private static void put(
            float x,
            float y,
            float z,
            float u,
            float v,
            int rgba,
            float lu,
            float lv,
            float nx,
            float ny,
            float nz) {
        final Extras e = cur;
        final ByteBuffer b = ByteBuffer.wrap(e.v).order(ByteOrder.nativeOrder());
        final int o = e.vc * 32;
        b.putFloat(o, A[0] * x + A[3] * y + A[6] * z + A[9]);
        b.putFloat(o + 4, A[1] * x + A[4] * y + A[7] * z + A[10]);
        b.putFloat(o + 8, A[2] * x + A[5] * y + A[8] * z + A[11]);
        b.putFloat(o + 12, u);
        b.putFloat(o + 16, v);
        b.putInt(o + 20, rgba);
        b.putShort(o + 24, (short) lu);
        b.putShort(o + 26, (short) lv);
        float qx = A[0] * nx + A[3] * ny + A[6] * nz,
                qy = A[1] * nx + A[4] * ny + A[7] * nz,
                qz = A[2] * nx + A[5] * ny + A[8] * nz;
        final float l = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
        if (l > 1.0e-6F) {
            qx /= l;
            qy /= l;
            qz /= l;
        }
        b.put(o + 28, (byte) Math.round(qx * 127.0F));
        b.put(o + 29, (byte) Math.round(qy * 127.0F));
        b.put(o + 30, (byte) Math.round(qz * 127.0F));
        b.put(o + 31, (byte) (LegionState.lighting && l > 1.0e-6F ? 127 : 0));
        e.vc++;
    }

    private static int stateColor() {
        return rgba(LegionState.r, LegionState.g, LegionState.b, LegionState.a);
    }

    public static void recordBuilder(com.mojang.blaze3d.vertex.BufferBuilder bb) {
        if (cur == null) {
            return;
        }
        try {
            final com.mojang.blaze3d.vertex.VertexFormat f = bb.getFormat();
            final int count = bb.getVertexCount(), mode = bb.getDrawMode();
            if (count <= 0
                    || mode != 7 && mode != 4
                    || f.getVertexSize() < 12
                    || !batch(mode, count)) {
                return;
            }
            toOrigin();
            final int stride = f.getVertexSize();
            final int uvO = f.hasUv(0) ? f.getUvOffset(0) : -1,
                    lmO = f.hasUv(1) ? f.getUvOffset(1) : -1;
            final int colO = f.hasColor() ? f.getColorOffset() : -1,
                    nO = f.hasNormal() ? f.getNormalOffset() : -1;
            final ByteBuffer d = bb.getBuffer().duplicate().order(ByteOrder.nativeOrder());
            final int sc = stateColor();
            for (int i = 0; i < count; i++) {
                final int o = i * stride;
                put(
                        d.getFloat(o),
                        d.getFloat(o + 4),
                        d.getFloat(o + 8),
                        uvO >= 0 ? d.getFloat(o + uvO) : 0.0F,
                        uvO >= 0 ? d.getFloat(o + uvO + 4) : 0.0F,
                        colO >= 0 ? d.getInt(o + colO) : sc,
                        lmO >= 0 ? d.getShort(o + lmO) : LegionState.lu,
                        lmO >= 0 ? d.getShort(o + lmO + 2) : LegionState.lv,
                        nO >= 0 ? d.get(o + nO) / 127.0F : 0.0F,
                        nO >= 0 ? d.get(o + nO + 1) / 127.0F : 0.0F,
                        nO >= 0 ? d.get(o + nO + 2) / 127.0F : 0.0F);
            }
        } catch (Throwable t) {
            cur = null;
        }
    }

    public static void recordModel(float[] w, int n, int stride) {
        if (cur == null || n <= 0 || !batch(7, n)) {
            return;
        }
        toOrigin();
        final int sc = stateColor();
        for (int i = 0; i < n; i++) {
            final int o = i * stride;
            put(
                    w[o],
                    w[o + 1],
                    w[o + 2],
                    w[o + 3],
                    w[o + 4],
                    sc,
                    LegionState.lu,
                    LegionState.lv,
                    w[o + 5],
                    w[o + 6],
                    w[o + 7]);
        }
    }

    public static void recordPart(net.minecraft.client.render.model.ModelPart part, float scale) {
        if (cur == null) {
            return;
        }
        try {
            toOrigin();
            recordPart(part, scale, A.clone());
        } catch (Throwable t) {
            cur = null;
        }
    }

    private static void recordPart(
            net.minecraft.client.render.model.ModelPart part, float scale, float[] parent) {
        if (part.invisible || !part.visible) {
            return;
        }
        final float cx = (float) Math.cos(part.rotationX), sx = (float) Math.sin(part.rotationX);
        final float cy = (float) Math.cos(part.rotationY), sy = (float) Math.sin(part.rotationY);
        final float cz = (float) Math.cos(part.rotationZ), sz = (float) Math.sin(part.rotationZ);
        final float[] local = {
            cz * cy,
            sz * cy,
            -sy,
            cz * sy * sx - sz * cx,
            sz * sy * sx + cz * cx,
            cy * sx,
            cz * sy * cx + sz * sx,
            sz * sy * cx - cz * sx,
            cy * cx,
            part.translateX + part.pivotX * scale,
            part.translateY + part.pivotY * scale,
            part.translateZ + part.pivotZ * scale
        };
        final float[] m = new float[12];
        mul(parent, local, 0, m);
        final float[] a = EntityEngine.mesh(part);
        if (a != null && a.length > 0) {
            final int n = a.length / 8;
            if (batch(7, n)) {
                System.arraycopy(m, 0, A, 0, 12);
                final int sc = stateColor();
                for (int i = 0; i < n; i++) {
                    final int o = i * 8;
                    put(
                            a[o] * scale,
                            a[o + 1] * scale,
                            a[o + 2] * scale,
                            a[o + 3],
                            a[o + 4],
                            sc,
                            LegionState.lu,
                            LegionState.lv,
                            a[o + 5],
                            a[o + 6],
                            a[o + 7]);
                }
            }
        }
        if (part.children != null) {
            for (Object c : part.children) {
                recordPart((net.minecraft.client.render.model.ModelPart) c, scale, m);
            }
        }
    }

    static final class WorldSnap {
        boolean outline;
        final double[] box = new double[6];
        int cracks;
        final double[] crackBox = new double[8 * 6];
        final float[] crackUv = new float[8 * 4];
        final float[] shR = new float[64], shA = new float[64];
    }

    private static volatile int shadowTexId;
    private static long shadowTexAt;

    static void snapWorld(
            net.minecraft.client.Minecraft mc, WorldSnap w, Object[] refs, int count) {
        w.outline = false;
        w.cracks = 0;
        try {
            final net.minecraft.client.world.ClientWorld world = mc.world;
            final net.minecraft.world.HitResult hr = mc.crosshairTarget;
            if (world != null
                    && hr != null
                    && hr.type == net.minecraft.world.HitResult.Type.BLOCK
                    && !mc.options.hideGui
                    && ((dev.apex.mixin.GameRendererLightInvoker) mc.gameRenderer)
                            .nyxel$outline()) {
                final net.minecraft.util.math.BlockPos bp = hr.getPos();
                final net.minecraft.block.state.BlockState st = world.getBlockState(bp);
                final net.minecraft.block.Block b = st.getBlock();
                if (b.getMaterial() != net.minecraft.block.material.Material.AIR) {
                    b.updateShape(world, bp);
                    final net.minecraft.util.math.Box bb = b.getOutlineShape(world, bp);
                    if (bb != null) {
                        w.box[0] = bb.minX - 0.002;
                        w.box[1] = bb.minY - 0.002;
                        w.box[2] = bb.minZ - 0.002;
                        w.box[3] = bb.maxX + 0.002;
                        w.box[4] = bb.maxY + 0.002;
                        w.box[5] = bb.maxZ + 0.002;
                        w.outline = true;
                    }
                }
            }
            if (world != null) {
                final dev.apex.mixin.ShadowWorldRendererAccessor wr =
                        (dev.apex.mixin.ShadowWorldRendererAccessor) mc.worldRenderer;
                final net.minecraft.client.render.texture.TextureAtlasSprite[] tex =
                        wr.nyxel$cracks();
                for (net.minecraft.client.render.world.BlockMiningProgress m :
                        wr.nyxel$mining().values()) {
                    if (w.cracks == 8 || tex == null) {
                        break;
                    }
                    final int stage = m.getProgress();
                    final net.minecraft.util.math.BlockPos bp = m.getPos();
                    if (stage < 0 || stage >= tex.length || tex[stage] == null) {
                        continue;
                    }
                    final net.minecraft.block.state.BlockState st = world.getBlockState(bp);
                    final net.minecraft.block.Block b = st.getBlock();
                    if (b.getMaterial() == net.minecraft.block.material.Material.AIR) {
                        continue;
                    }
                    b.updateShape(world, bp);
                    final net.minecraft.util.math.Box bb = b.getOutlineShape(world, bp);
                    if (bb == null) {
                        continue;
                    }
                    final int k = w.cracks++;
                    w.crackBox[k * 6] = bb.minX;
                    w.crackBox[k * 6 + 1] = bb.minY;
                    w.crackBox[k * 6 + 2] = bb.minZ;
                    w.crackBox[k * 6 + 3] = bb.maxX;
                    w.crackBox[k * 6 + 4] = bb.maxY;
                    w.crackBox[k * 6 + 5] = bb.maxZ;
                    w.crackUv[k * 4] = tex[stage].getUMin();
                    w.crackUv[k * 4 + 1] = tex[stage].getVMin();
                    w.crackUv[k * 4 + 2] = tex[stage].getUMax();
                    w.crackUv[k * 4 + 3] = tex[stage].getVMax();
                }
            }
            final net.minecraft.client.render.entity.EntityRenderDispatcher d =
                    mc.getEntityRenderDispatcher();
            for (int i = 0; i < count && i < w.shR.length; i++) {
                w.shR[i] = 0.0F;
                if (refs[i] instanceof net.minecraft.entity.Entity) {
                    final net.minecraft.entity.Entity e = (net.minecraft.entity.Entity) refs[i];
                    final Object r = d.getRenderer(e);
                    if (r instanceof dev.apex.mixin.ShadowEntityRendererAccessor
                            && !e.isInvisible()) {
                        float rad =
                                ((dev.apex.mixin.ShadowEntityRendererAccessor) r)
                                        .nyxel$shadowSize();
                        if (e instanceof net.minecraft.entity.living.LivingEntity
                                && ((net.minecraft.entity.living.LivingEntity) e).isBaby()) {
                            rad *= 0.5F;
                        }
                        w.shR[i] = Math.min(rad, 32.0F);
                        w.shA[i] =
                                ((dev.apex.mixin.ShadowEntityRendererAccessor) r)
                                        .nyxel$shadowDarkness();
                    }
                }
            }
            final long now = System.nanoTime();
            if (now - shadowTexAt > 5_000_000_000L) {
                shadowTexAt = now;
                final net.minecraft.client.render.texture.Texture t =
                        mc.getTextureManager()
                                .get(
                                        dev.apex.mixin.ShadowEntityRendererAccessor
                                                .nyxel$shadowTexture());
                shadowTexId = t == null ? 0 : t.getGlId();
            }
        } catch (Throwable t) {
            w.outline = false;
            w.cracks = 0;
        }
    }

    private static final class Anim {
        java.util.List<int[][]> frames;
        net.minecraft.client.resource.metadata.AnimationMetadata meta;
        int x, y, w, h, index, ticks, shownFrame = -1;
        net.minecraft.client.render.texture.TextureAtlasSprite sprite;
    }

    private static volatile Anim[] anims = new Anim[0];
    private static volatile long animTickAt;
    private static long animListAt;
    private static boolean animTouched;
    private static MethodHandle texSub;

    static void snapAnims(net.minecraft.client.Minecraft mc, long tickAt) {
        try {
            final long now = System.nanoTime();
            Anim[] a = anims;
            if (now - animListAt > 5_000_000_000L) {
                animListAt = now;
                final java.util.List<net.minecraft.client.render.texture.TextureAtlasSprite> list =
                        ((dev.apex.mixin.ShadowAtlasAccessor) mc.getBlocksAtlas()).nyxel$animated();
                final java.util.ArrayList<Anim> out = new java.util.ArrayList<>();
                for (net.minecraft.client.render.texture.TextureAtlasSprite sp : list) {
                    if (sp.getClass()
                                    != net.minecraft.client.render.texture.TextureAtlasSprite.class
                            || !dev.apex.misc.Extras.animAllowed(
                                    dev.apex.misc.Extras.animKind(sp.getName()))) {
                        continue;
                    }
                    final dev.apex.mixin.ShadowSpriteAccessor sa =
                            (dev.apex.mixin.ShadowSpriteAccessor) sp;
                    if (sa.nyxel$animation() == null
                            || sa.nyxel$frames() == null
                            || sa.nyxel$frames().size() < 2) {
                        continue;
                    }
                    final Anim n = new Anim();
                    n.sprite = sp;
                    n.frames = sa.nyxel$frames();
                    n.meta = sa.nyxel$animation();
                    n.x = sa.nyxel$x();
                    n.y = sa.nyxel$y();
                    n.w = sp.getWidth();
                    n.h = sp.getHeight();
                    out.add(n);
                }
                a = out.toArray(new Anim[0]);
            }
            for (Anim n : a) {
                final dev.apex.mixin.ShadowSpriteAccessor sa =
                        (dev.apex.mixin.ShadowSpriteAccessor) n.sprite;
                n.index = sa.nyxel$frameIndex();
                n.ticks = sa.nyxel$frameTicks();
            }
            anims = a;
            animTickAt = tickAt;
        } catch (Throwable t) {
            anims = new Anim[0];
        }
    }

    private static int frameOf(Anim n, int entry) {
        final int c = n.meta.getFrameCount();
        return c > 0 ? n.meta.getIndex(entry) : entry;
    }

    private static int frameAfter(Anim n, int ticks) {
        final int c = n.meta.getFrameCount();
        final int entries = c > 0 ? c : n.frames.size();
        int index = n.index, t = n.ticks;
        for (int k = 0; k < ticks && k < 4096; k++) {
            t++;
            if (t >= n.meta.getTime(index)) {
                index = (index + 1) % entries;
                t = 0;
            }
        }
        return frameOf(n, index);
    }

    private static void upload(int atlas, Anim n, int frame) throws Throwable {
        if (frame < 0 || frame >= n.frames.size()) {
            return;
        }
        if (texSub == null) {
            texSub =
                    h(
                            "GL11C",
                            "glTexSubImage2D",
                            void.class,
                            int.class,
                            int.class,
                            int.class,
                            int.class,
                            int.class,
                            int.class,
                            int.class,
                            int.class,
                            int[].class);
        }
        GL11C.glBindTexture(0x0DE1, atlas);
        final int[][] data = n.frames.get(frame);
        for (int l = 0; l < data.length; l++) {
            final int w = Math.max(1, n.w >> l), h = Math.max(1, n.h >> l);
            if (data[l] == null || data[l].length < w * h) {
                break;
            }
            texSub.invoke(0x0DE1, l, n.x >> l, n.y >> l, w, h, 32993, 33639, data[l]);
        }
        n.shownFrame = frame;
    }

    static void animateAtlas(int atlas, long nowC) {
        if (atlas == 0 || !ready()) {
            return;
        }
        final Anim[] a = anims;
        final long base = animTickAt;
        final int ticks = (int) Math.max(0L, (nowC - base) / 50_000_000L);
        if (ticks == 0 && !animTouched) {
            return;
        }
        try {
            for (Anim n : a) {
                final int want = frameAfter(n, ticks);
                if (n.shownFrame < 0) {
                    n.shownFrame = frameOf(n, n.index);
                }
                if (want != n.shownFrame) {
                    upload(atlas, n, want);
                    animTouched = true;
                }
            }
            GL11C.glBindTexture(0x0DE1, 0);
        } catch (Throwable t) {
            anims = new Anim[0];
        }
    }

    static void settleAtlas(int atlas) {
        if (!animTouched || atlas == 0) {
            return;
        }
        animTouched = false;
        try {
            for (Anim n : anims) {
                final int f = frameOf(n, n.index);
                if (n.shownFrame >= 0 && n.shownFrame != f) {
                    upload(atlas, n, f);
                }
                n.shownFrame = f;
            }
            GL11C.glBindTexture(0x0DE1, 0);
        } catch (Throwable ignored) {
        }
    }

    private static final ByteBuffer WB =
            ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
    private static int wVbo, vaoW;

    private static void wv(double x, double y, double z, float u, float v, int rgba, int lm) {
        WB.putFloat((float) x)
                .putFloat((float) y)
                .putFloat((float) z)
                .putFloat(u)
                .putFloat(v)
                .putInt(rgba);
        WB.putShort((short) (lm & 0xFFFF)).putShort((short) (lm >>> 16));
    }

    static void drawWorld(
            WorldSnap w,
            int count,
            double[] pos,
            boolean[] gone,
            double[] mv,
            float[] pj,
            double cx,
            double cy,
            double cz,
            Hitchless.FogSnap fog,
            int lightTex,
            int atlasTex) {
        if (w == null || !ready()) {
            return;
        }
        try {
            if (wVbo == 0) {
                wVbo = (int) GL15C.glGenBuffers();
                vaoW = (int) GL30C.glGenVertexArrays();
                GL30C.glBindVertexArray(vaoW);
                GL15C.glBindBuffer(0x8892, wVbo);
                GL15C.glBufferData(0x8892, (long) WB.capacity(), 0x88E8);
                layout(28);
            }
            WB.clear();
            final net.minecraft.client.world.ClientWorld world =
                    net.minecraft.client.Minecraft.getInstance().world;
            if (shadowTexId != 0 && world != null) {
                for (int i = 0; i < count && i < w.shR.length; i++) {
                    final float r = w.shR[i];
                    if (r <= 0.0F || gone != null && gone[i]) {
                        continue;
                    }
                    final double ex = pos[i * 3], ey = pos[i * 3 + 1], ez = pos[i * 3 + 2];
                    final int x0 = (int) Math.floor(ex - r),
                            x1 = (int) Math.floor(ex + r),
                            z0 = (int) Math.floor(ez - r),
                            z1 = (int) Math.floor(ez + r);
                    final int y0 = (int) Math.floor(ey - r), y1 = (int) Math.floor(ey);
                    for (int bx = x0; bx <= x1; bx++) {
                        for (int bz = z0; bz <= z1; bz++) {
                            for (int by = y0; by <= y1; by++) {
                                if (WB.remaining() < 4 * 28) {
                                    break;
                                }
                                final net.minecraft.util.math.BlockPos bp =
                                        new net.minecraft.util.math.BlockPos(bx, by, bz);
                                final net.minecraft.block.state.BlockState st =
                                        world.getBlockState(bp);
                                final net.minecraft.block.Block b = st.getBlock();
                                if (b.getRenderType() == -1 || !b.isFullCube()) {
                                    continue;
                                }
                                final double top = by + 1.0;
                                final double alpha =
                                        (w.shA[i] - (ey - top) / 2.0)
                                                * 0.5
                                                * world.getBrightness(bp.up());
                                if (alpha <= 0.0 || ey < top - 0.01) {
                                    continue;
                                }
                                final int col =
                                        rgba(1.0F, 1.0F, 1.0F, (float) Math.min(1.0, alpha));
                                final double y = top + 0.015625 - cy;
                                final double ax = bx, bx2 = bx + 1.0, az = bz, bz2 = bz + 1.0;
                                final float u0 = (float) ((ex - ax) / 2.0 / r + 0.5),
                                        u1 = (float) ((ex - bx2) / 2.0 / r + 0.5);
                                final float v0 = (float) ((ez - az) / 2.0 / r + 0.5),
                                        v1 = (float) ((ez - bz2) / 2.0 / r + 0.5);
                                wv(ax - cx, y, az - cz, u0, v0, col, 0xF000F0);
                                wv(ax - cx, y, bz2 - cz, u0, v1, col, 0xF000F0);
                                wv(bx2 - cx, y, bz2 - cz, u1, v1, col, 0xF000F0);
                                wv(bx2 - cx, y, az - cz, u1, v0, col, 0xF000F0);
                            }
                        }
                    }
                }
            }
            final int shCount = WB.position() / 28;
            for (int k = 0; k < w.cracks; k++) {
                final double[] q = w.crackBox;
                final int o = k * 6;
                final double xa = q[o] - cx,
                        ya = q[o + 1] - cy,
                        za = q[o + 2] - cz,
                        xb = q[o + 3] - cx,
                        yb = q[o + 4] - cy,
                        zb = q[o + 5] - cz;
                final float u0 = w.crackUv[k * 4],
                        v0 = w.crackUv[k * 4 + 1],
                        u1 = w.crackUv[k * 4 + 2],
                        v1 = w.crackUv[k * 4 + 3];
                final int col = rgba(1.0F, 1.0F, 1.0F, 0.5F);
                final double[][] f = {
                    {xa, ya, za, xb, ya, za, xb, ya, zb, xa, ya, zb},
                    {xa, yb, zb, xb, yb, zb, xb, yb, za, xa, yb, za},
                    {xa, yb, za, xb, yb, za, xb, ya, za, xa, ya, za},
                    {xb, yb, zb, xa, yb, zb, xa, ya, zb, xb, ya, zb},
                    {xa, yb, zb, xa, yb, za, xa, ya, za, xa, ya, zb},
                    {xb, yb, za, xb, yb, zb, xb, ya, zb, xb, ya, za}
                };
                for (double[] fc : f) {
                    wv(fc[0], fc[1], fc[2], u0, v0, col, 0xF000F0);
                    wv(fc[3], fc[4], fc[5], u1, v0, col, 0xF000F0);
                    wv(fc[6], fc[7], fc[8], u1, v1, col, 0xF000F0);
                    wv(fc[9], fc[10], fc[11], u0, v1, col, 0xF000F0);
                }
            }
            final int crCount = WB.position() / 28 - shCount;
            final int lnFirst = WB.position() / 28;
            if (w.outline) {
                final double[] q = w.box;
                final double xa = q[0] - cx,
                        ya = q[1] - cy,
                        za = q[2] - cz,
                        xb = q[3] - cx,
                        yb = q[4] - cy,
                        zb = q[5] - cz;
                final int col = rgba(0.0F, 0.0F, 0.0F, 0.4F);
                final double[][] e = {
                    {xa, ya, za, xb, ya, za},
                    {xb, ya, za, xb, ya, zb},
                    {xb, ya, zb, xa, ya, zb},
                    {xa, ya, zb, xa, ya, za},
                    {xa, yb, za, xb, yb, za},
                    {xb, yb, za, xb, yb, zb},
                    {xb, yb, zb, xa, yb, zb},
                    {xa, yb, zb, xa, yb, za},
                    {xa, ya, za, xa, yb, za},
                    {xb, ya, za, xb, yb, za},
                    {xb, ya, zb, xb, yb, zb},
                    {xa, ya, zb, xa, yb, zb}
                };
                for (double[] l : e) {
                    wv(l[0], l[1], l[2], 0.0F, 0.0F, col, 0xF000F0);
                    wv(l[3], l[4], l[5], 0.0F, 0.0F, col, 0xF000F0);
                }
            }
            final int lnCount = WB.position() / 28 - lnFirst;
            if (WB.position() == 0) {
                return;
            }
            WB.flip();
            GL15C.glBindBuffer(0x8892, wVbo);
            GL15C.glBufferSubData(0x8892, 0L, WB);
            WB.clear();
            GL20C.glUseProgram(progP);
            GL30C.glBindVertexArray(vaoW);
            GL20C.glUniformMatrix4fv(pMV, false, floats(mv));
            GL20C.glUniformMatrix4fv(pP, false, pj);
            fogUniforms(pFog, pFogMode, pFogS, pFogE, pFogD, pFogC, fog);
            GL13C.glActiveTexture(0x84C1);
            GL11C.glBindTexture(0x0DE1, lightTex);
            GL13C.glActiveTexture(0x84C0);
            GL11C.glEnable(0x0B71);
            GL11C.glDepthFunc(0x0203);
            depthMask.invoke(false);
            GL11C.glEnable(0x0BE2);
            if (shCount > 0) {
                GL11C.glBlendFunc(0x0302, 0x0303);
                GL11C.glBindTexture(0x0DE1, shadowTexId);
                drawQuads(0, shCount);
            }
            if (crCount > 0) {
                GL11C.glBlendFunc(0x0306, 0x0300);
                GL11C.glBindTexture(0x0DE1, atlasTex);
                GL11C.glEnable(0x8037);
                GL11C.glPolygonOffset(-3.0F, -3.0F);
                drawQuads(shCount, crCount);
                GL11C.glPolygonOffset(0.0F, 0.0F);
                GL11C.glDisable(0x8037);
            }
            if (lnCount > 0) {
                GL11C.glBlendFunc(0x0302, 0x0303);
                GL11C.glBindTexture(0x0DE1, whiteTex);
                try {
                    GL11C.glLineWidth(2.0F);
                } catch (Throwable ignored) {
                }
                GL11C.glDrawArrays(1, lnFirst, lnCount);
                try {
                    GL11C.glLineWidth(1.0F);
                } catch (Throwable ignored) {
                }
            }
            GL11C.glDisable(0x0BE2);
            depthMask.invoke(true);
            GL11C.glDepthFunc(0x0201);
            GL11C.glBindTexture(0x0DE1, 0);
            GL15C.glBindBuffer(0x8892, 0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
        } catch (Throwable t) {
            fail();
            Apex.LOG.warn("Hitchless shadow renderer off after an error", t);
        }
    }

    static void geometry(
            ByteBuffer data,
            int bytes,
            int[] first,
            int[] cnt,
            int[] tex,
            int[] mode,
            boolean[] blend,
            int[] src,
            int[] dst,
            boolean[] mask,
            int n,
            double[] mv,
            float[] pj,
            Hitchless.FogSnap fog,
            int lightTex) {
        if (n == 0 || bytes == 0 || !ready()) {
            return;
        }
        try {
            if (gVbo == 0) {
                gVbo = (int) GL15C.glGenBuffers();
                vaoG = (int) GL30C.glGenVertexArrays();
                GL30C.glBindVertexArray(vaoG);
                GL15C.glBindBuffer(0x8892, gVbo);
                GL15C.glBufferData(0x8892, 4L << 20, 0x88E8);
                layout(32);
            }
            if (bytes > 4 << 20) {
                return;
            }
            data.position(0).limit(bytes);
            GL15C.glBindBuffer(0x8892, gVbo);
            GL15C.glBufferSubData(0x8892, 0L, data);
            data.clear();
            GL20C.glUseProgram(progX);
            GL30C.glBindVertexArray(vaoG);
            GL20C.glUniformMatrix4fv(xP, false, pj);
            lights(mv, xL0, xL1);
            fogUniforms(xFog, xFogMode, xFogS, xFogE, xFogD, xFogC, fog);
            GL13C.glActiveTexture(0x84C1);
            GL11C.glBindTexture(0x0DE1, lightTex);
            GL13C.glActiveTexture(0x84C0);
            GL11C.glEnable(0x0B71);
            GL11C.glDepthFunc(0x0203);
            GL11C.glDisable(0x0B44);
            drawBatches(first, cnt, tex, mode, blend, src, dst, mask, n);
            GL11C.glDisable(0x0BE2);
            depthMask.invoke(true);
            GL11C.glDepthFunc(0x0201);
            GL11C.glBindTexture(0x0DE1, 0);
            GL15C.glBindBuffer(0x8892, 0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
        } catch (Throwable t) {
            fail();
            Apex.LOG.warn("Hitchless shadow renderer off after an error", t);
        }
    }

    private static int gVbo, vaoG;

    private static MethodHandle depthMask;

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    private static boolean tried, ok, inited;
    private static int fails;
    private static long failAt, whyAt;

    private static void fail() {
        ok = false;
        fails++;
        failAt = System.nanoTime();
    }

    private static int progX,
            vaoX,
            xVbo,
            whiteTex,
            xP,
            xL0,
            xL1,
            xFog,
            xFogMode,
            xFogS,
            xFogE,
            xFogD,
            xFogC,
            xAlphaRef;
    private static final ByteBuffer XB =
            ByteBuffer.allocateDirect(4 << 20).order(ByteOrder.nativeOrder());
    private static final int[] xFirst = new int[512],
            xCount = new int[512],
            xTex = new int[512],
            xMode = new int[512],
            xSrc = new int[512],
            xDst = new int[512];
    private static final boolean[] xBlend = new boolean[512], xMask = new boolean[512];
    private static int xn;
    private static final String VS_X =
            "#version 430 core\n"
                    + "layout(location = 0) in vec3 aPos; layout(location = 1) in vec2 aUv; layout(location = 2) in vec4 aCol; layout(location = 3) in vec2 aLm;"
                    + " layout(location = 4) in vec4 aN;\n"
                    + "uniform mat4 P; uniform vec3 L0; uniform vec3 L1; out vec2 vUv; out vec4 vCol; out vec2 vLm; out float vDist;\n"
                    + "void main() { gl_Position = P * vec4(aPos, 1.0); vUv = aUv; vLm = aLm; vDist = abs(aPos.z);\n"
                    + "  vec3 lit = vec3(1.0); if (aN.w > 0.5) { vec3 n = normalize(aN.xyz);"
                    + " lit = min(vec3(0.4) + vec3(0.6) * max(dot(n, L0), 0.0) + vec3(0.6) * max(dot(n, L1), 0.0), vec3(1.0)); }\n"
                    + "  vCol = vec4(aCol.rgb * lit, aCol.a); }\n";
    private static final String FS_X_HEAD =
            "#version 430 core\n"
                    + "uniform sampler2D uTex; uniform sampler2D uLight; uniform float uAlphaRef;\n";
    private static volatile float[] fireUv;
    private static int fireVbo, vaoF;
    private static final ByteBuffer FIRE =
            ByteBuffer.allocateDirect(64 * 16 * 4 * 28).order(ByteOrder.nativeOrder());

    public static void fireSprites(float[] uv) {
        fireUv = uv;
    }

    private static int progE, progP, vaoE, vaoP, ssbo, instBuf, cmdBuf, pVbo;
    private static int eP, eL0, eL1, eFog, eFogMode, eFogS, eFogE, eFogD, eFogC, eAlphaRef, eGlint;
    private static int pMV, pP, pFog, pFogMode, pFogS, pFogE, pFogD, pFogC;
    private static final int REC_CAP = 1 << 20, INST_CAP = 8192, CMD_CAP = 4096;
    private static ByteBuffer recBytes, instBytes, cmdBytes, pBytes;
    private static FloatBuffer recF;
    private static IntBuffer instI, cmdI;
    private static float[] posed = new float[8192];
    private static final Legion.Pose POSE = new Legion.Pose();

    private static final String VS_E =
            "#version 430 core\n"
                    + "layout(std430, binding = 0) readonly buffer Inst { float d[]; };\n"
                    + "layout(location = 0) in vec3 aPos; layout(location = 1) in vec2 aUv; layout(location = 2) in vec4 aN4;"
                    + " layout(location = 3) in float aBone; layout(location = 4) in int aRec;\n"
                    + "uniform mat4 P; uniform vec3 L0; uniform vec3 L1;\n"
                    + "out vec3 vUv; out vec4 vCol; out vec2 vLm; out float vDist; out float vOv;\n"
                    + "void main() {\n"
                    + "  int b = aRec;\n"
                    + "  mat4 mv = mat4(d[b], d[b+1], d[b+2], 0.0, d[b+3], d[b+4], d[b+5], 0.0, d[b+6], d[b+7], d[b+8], 0.0, d[b+9], d[b+10], d[b+11], 1.0);\n"
                    + "  int o = b + "
                    + Legion.HEAD_FLOATS
                    + " + int(aBone) * 12;\n"
                    + "  vec4 r0 = vec4(d[o], d[o+1], d[o+2], d[o+3]); vec4 r1 = vec4(d[o+4], d[o+5], d[o+6], d[o+7]);"
                    + " vec4 r2 = vec4(d[o+8], d[o+9], d[o+10], d[o+11]);\n"
                    + "  vec4 v4 = vec4(aPos, 1.0);\n"
                    + "  vec3 p = vec3(dot(r0, v4), dot(r1, v4), dot(r2, v4));\n"
                    + "  vec3 n = vec3(dot(r0.xyz, aN4.xyz), dot(r1.xyz, aN4.xyz), dot(r2.xyz, aN4.xyz));\n"
                    + "  vec4 e = mv * vec4(p, 1.0);\n"
                    + "  gl_Position = P * e;\n"
                    + "  vec4 col = vec4(d[b+16], d[b+17], d[b+18], d[b+19]);\n"
                    + "  vec2 uv = aUv;\n"
                    + "  if (d[b+15] > 0.5) { vCol = col; uv = vec2(d[b+20] * aUv.x + d[b+22] * aUv.y + d[b+24], d[b+21] * aUv.x + d[b+23] * aUv.y + d[b+25]); }\n"
                    + "  else { vec3 ne = mat3(mv) * n; float nl = length(ne); ne = nl > 0.0 ? ne / nl : vec3(0.0, 1.0, 0.0);\n"
                    + "    vec3 lit = vec3(0.4) + vec3(0.6) * max(dot(ne, L0), 0.0) + vec3(0.6) * max(dot(ne, L1), 0.0);\n"
                    + "    vCol = vec4(min(lit, vec3(1.0)) * col.rgb, col.a); }\n"
                    + "  vUv = vec3(uv, d[b+14]); vLm = vec2(d[b+12], d[b+13]); vDist = abs(e.z); vOv = d[b+15] > 0.5 ? 0.0 : d[b+26];\n"
                    + "}\n";
    private static final String FOG =
            "uniform int uFog; uniform int uFogMode; uniform float fS; uniform float fE; uniform float fD; uniform vec3 fC;\n"
                    + "vec3 fog(vec3 c, float dist) { if (uFog == 0) return c; float f;\n"
                    + "  if (uFogMode == 9729) f = (fE - dist) / max(fE - fS, 1e-4); else if (uFogMode == 2049) { float x = fD * dist; f = exp(-x * x); }"
                    + " else f = exp(-fD * dist);\n"
                    + "  return mix(fC, c, clamp(f, 0.0, 1.0)); }\n";
    private static final String FS_E =
            "#version 430 core\n"
                    + "uniform sampler2DArray uTex; uniform sampler2D uLight; uniform float uAlphaRef; uniform int uGlint;\n"
                    + FOG
                    + "in vec3 vUv; in vec4 vCol; in vec2 vLm; in float vDist; in float vOv; out vec4 o;\n"
                    + "void main() { vec4 c = texture(uTex, vUv) * vCol; c.rgb = mix(c.rgb, vec3(1.0, 0.0, 0.0), vOv);\n"
                    + "  c.rgb *= texture(uLight, (vLm + 8.0) / 256.0).rgb;\n"
                    + "  if (uGlint == 0 && c.a <= uAlphaRef) discard;\n"
                    + "  c.rgb = fog(c.rgb, vDist); o = c; }\n";
    private static final String VS_P =
            "#version 430 core\n"
                    + "layout(location = 0) in vec3 aPos; layout(location = 1) in vec2 aUv; layout(location = 2) in vec4 aCol; layout(location = 3) in vec2 aLm;\n"
                    + "uniform mat4 MV; uniform mat4 P; out vec2 vUv; out vec4 vCol; out vec2 vLm; out float vDist;\n"
                    + "void main() { vec4 e = MV * vec4(aPos, 1.0); gl_Position = P * e; vUv = aUv; vCol = aCol; vLm = aLm; vDist = abs(e.z); }\n";
    private static final String FS_P =
            "#version 430 core\n"
                    + "uniform sampler2D uTex; uniform sampler2D uLight;\n"
                    + FOG
                    + "in vec2 vUv; in vec4 vCol; in vec2 vLm; in float vDist; out vec4 o;\n"
                    + "void main() { vec4 c = texture(uTex, vUv) * vCol; c.rgb *= texture(uLight, (vLm + 8.0) / 256.0).rgb;\n"
                    + "  if (c.a <= 0.003921569) discard; c.rgb = fog(c.rgb, vDist); o = c; }\n";

    private static int shader(int type, String src) throws Throwable {
        final int s = (int) GL20C.glCreateShader(type);
        GL20C.glShaderSource(s, (CharSequence) src);
        GL20C.glCompileShader(s);
        if ((int) GL20C.glGetShaderi(s, 0x8B81) == 0) {
            throw new IllegalStateException("shadow shader: " + GL20C.glGetShaderInfoLog(s));
        }
        return s;
    }

    private static int program(String vs, String fs) throws Throwable {
        final int p = (int) GL20C.glCreateProgram();
        GL20C.glAttachShader(p, shader(0x8B31, vs));
        GL20C.glAttachShader(p, shader(0x8B30, fs));
        GL20C.glLinkProgram(p);
        if ((int) GL20C.glGetProgrami(p, 0x8B82) == 0) {
            throw new IllegalStateException("shadow program: " + GL20C.glGetProgramInfoLog(p));
        }
        return p;
    }

    private static int loc(int p, String n) throws Throwable {
        return (int) GL20C.glGetUniformLocation(p, (CharSequence) n);
    }

    static boolean ready() {
        if (tried) {
            if (!ok && inited && fails < 4 && System.nanoTime() - failAt > 5_000_000_000L) {
                ok = true;
            }
            return ok;
        }
        if (Legion.meshVbo() == 0) {
            return false;
        }
        tried = true;
        try {
            final Class<?> V = void.class,
                    I = int.class,
                    J = long.class,
                    Z = boolean.class,
                    F = float.class,
                    S = CharSequence.class;
            depthMask = h("GL11C", "glDepthMask", V, Z);

            progE = program(VS_E, FS_E);
            GL20C.glUseProgram(progE);
            GL20C.glUniform1i(loc(progE, "uTex"), 0);
            GL20C.glUniform1i(loc(progE, "uLight"), 1);
            eP = loc(progE, "P");
            eL0 = loc(progE, "L0");
            eL1 = loc(progE, "L1");
            eFog = loc(progE, "uFog");
            eFogMode = loc(progE, "uFogMode");
            eFogS = loc(progE, "fS");
            eFogE = loc(progE, "fE");
            eFogD = loc(progE, "fD");
            eFogC = loc(progE, "fC");
            eAlphaRef = loc(progE, "uAlphaRef");
            eGlint = loc(progE, "uGlint");
            progP = program(VS_P, FS_P);
            GL20C.glUseProgram(progP);
            GL20C.glUniform1i(loc(progP, "uTex"), 0);
            GL20C.glUniform1i(loc(progP, "uLight"), 1);
            pMV = loc(progP, "MV");
            pP = loc(progP, "P");
            pFog = loc(progP, "uFog");
            pFogMode = loc(progP, "uFogMode");
            pFogS = loc(progP, "fS");
            pFogE = loc(progP, "fE");
            pFogD = loc(progP, "fD");
            pFogC = loc(progP, "fC");
            GL20C.glUseProgram(0);

            recBytes = ByteBuffer.allocateDirect(REC_CAP * 4).order(ByteOrder.nativeOrder());
            recF = recBytes.asFloatBuffer();
            instBytes = ByteBuffer.allocateDirect(INST_CAP * 4).order(ByteOrder.nativeOrder());
            instI = instBytes.asIntBuffer();
            cmdBytes = ByteBuffer.allocateDirect(CMD_CAP * 20).order(ByteOrder.nativeOrder());
            cmdI = cmdBytes.asIntBuffer();
            ssbo = (int) GL15C.glGenBuffers();
            GL15C.glBindBuffer(0x90D2, ssbo);
            GL15C.glBufferData(0x90D2, (long) REC_CAP * 4L, 0x88E8);
            instBuf = (int) GL15C.glGenBuffers();
            GL15C.glBindBuffer(0x8892, instBuf);
            GL15C.glBufferData(0x8892, (long) INST_CAP * 4L, 0x88E8);
            cmdBuf = (int) GL15C.glGenBuffers();
            GL15C.glBindBuffer(0x8F3F, cmdBuf);
            GL15C.glBufferData(0x8F3F, (long) CMD_CAP * 20L, 0x88E8);
            GL15C.glBindBuffer(0x8F3F, 0);
            GL15C.glBindBuffer(0x90D2, 0);
            vaoE = (int) GL30C.glGenVertexArrays();
            GL30C.glBindVertexArray(vaoE);
            GL15C.glBindBuffer(0x8892, Legion.meshVbo());
            GL20C.glVertexAttribPointer(0, 3, 0x1406, false, 32, 0L);
            GL20C.glVertexAttribPointer(1, 2, 0x1406, false, 32, 12L);
            GL20C.glVertexAttribPointer(2, 4, 0x8D9F, true, 32, 20L);
            GL20C.glVertexAttribPointer(3, 1, 0x1401, false, 32, 24L);
            GL15C.glBindBuffer(0x8893, Legion.ebo());
            GL15C.glBindBuffer(0x8892, instBuf);
            GL30C.glVertexAttribIPointer(4, 1, 0x1404, 0, 0L);
            for (int a = 0; a < 5; a++) {
                GL20C.glEnableVertexAttribArray(a);
            }
            GL33C.glVertexAttribDivisor(4, 1);
            pVbo = (int) GL15C.glGenBuffers();
            vaoP = (int) GL30C.glGenVertexArrays();
            GL30C.glBindVertexArray(vaoP);
            GL15C.glBindBuffer(0x8892, pVbo);
            GL15C.glBufferData(0x8892, 4L << 20, 0x88E8);
            layout(28);
            GL30C.glBindVertexArray(0);
            GL15C.glBindBuffer(0x8892, 0);
            pBytes = ByteBuffer.allocateDirect(4 << 20).order(ByteOrder.nativeOrder());
            progX =
                    program(
                            VS_X,
                            FS_X_HEAD
                                    + FOG
                                    + "in vec2 vUv; in vec4 vCol; in vec2 vLm; in float vDist; out vec4 o;\n"
                                    + "void main() { vec4 c = texture(uTex, vUv) * vCol; c.rgb *= texture(uLight, (vLm + 8.0) / 256.0).rgb;\n"
                                    + "  if (c.a <= uAlphaRef) discard; c.rgb = fog(c.rgb, vDist); o = c; }\n");
            GL20C.glUseProgram(progX);
            GL20C.glUniform1i(loc(progX, "uTex"), 0);
            GL20C.glUniform1i(loc(progX, "uLight"), 1);
            xP = loc(progX, "P");
            xL0 = loc(progX, "L0");
            xL1 = loc(progX, "L1");
            xFog = loc(progX, "uFog");
            xFogMode = loc(progX, "uFogMode");
            xFogS = loc(progX, "fS");
            xFogE = loc(progX, "fE");
            xFogD = loc(progX, "fD");
            xFogC = loc(progX, "fC");
            xAlphaRef = loc(progX, "uAlphaRef");
            GL20C.glUseProgram(0);
            xVbo = (int) GL15C.glGenBuffers();
            vaoX = (int) GL30C.glGenVertexArrays();
            GL30C.glBindVertexArray(vaoX);
            GL15C.glBindBuffer(0x8892, xVbo);
            GL15C.glBufferData(0x8892, (long) XB.capacity(), 0x88E8);
            layout(32);
            GL30C.glBindVertexArray(0);
            GL15C.glBindBuffer(0x8892, 0);
            whiteTex = (int) GL11C.glGenTextures();
            GL11C.glBindTexture(0x0DE1, whiteTex);
            final ByteBuffer wpx = ByteBuffer.allocateDirect(4);
            wpx.put((byte) -1).put((byte) -1).put((byte) -1).put((byte) -1).flip();
            GL11C.glTexImage2D(0x0DE1, 0, 0x8058, 1, 1, 0, 0x1908, 0x1401, wpx);
            GL11C.glTexParameteri(0x0DE1, 0x2801, 0x2600);
            GL11C.glTexParameteri(0x0DE1, 0x2800, 0x2600);
            GL11C.glBindTexture(0x0DE1, 0);
            fireVbo = (int) GL15C.glGenBuffers();
            vaoF = (int) GL30C.glGenVertexArrays();
            GL30C.glBindVertexArray(vaoF);
            GL15C.glBindBuffer(0x8892, fireVbo);
            GL15C.glBufferData(0x8892, (long) FIRE.capacity(), 0x88E8);
            layout(28);
            GL30C.glBindVertexArray(0);
            GL15C.glBindBuffer(0x8892, 0);
            ok = inited = true;
            return true;
        } catch (Throwable t) {
            Apex.LOG.warn("Hitchless shadow renderer unavailable", t);
            ok = false;
            return false;
        }
    }

    private static final double[][] LIGHTS = {{0.2, 1.0, -0.7}, {-0.2, 1.0, 0.7}};

    private static void lights(double[] mv, int l0, int l1) throws Throwable {
        for (int k = 0; k < 2; k++) {
            final double[] Lk = LIGHTS[k];
            final double l = Math.sqrt(Lk[0] * Lk[0] + Lk[1] * Lk[1] + Lk[2] * Lk[2]);
            final double x = Lk[0] / l, y = Lk[1] / l, z = Lk[2] / l;
            final double ox = mv[0] * x + mv[4] * y + mv[8] * z,
                    oy = mv[1] * x + mv[5] * y + mv[9] * z,
                    oz = mv[2] * x + mv[6] * y + mv[10] * z;
            final double ol = Math.max(1.0e-9, Math.sqrt(ox * ox + oy * oy + oz * oz));
            GL20C.glUniform3f(
                    k == 0 ? l0 : l1, (float) (ox / ol), (float) (oy / ol), (float) (oz / ol));
        }
    }

    private static float[] floats(double[] mv) {
        final float[] f = new float[16];
        for (int k = 0; k < 16; k++) {
            f[k] = (float) mv[k];
        }
        return f;
    }

    private static void drawBatches(
            int[] first,
            int[] cnt,
            int[] tex,
            int[] mode,
            boolean[] blend,
            int[] src,
            int[] dst,
            boolean[] mask,
            int n)
            throws Throwable {
        for (int b = 0; b < n; b++) {
            GL11C.glBindTexture(0x0DE1, tex[b] != 0 ? tex[b] : whiteTex);
            if (blend[b]) {
                GL11C.glEnable(0x0BE2);
                GL11C.glBlendFunc(src[b], dst[b]);
            } else {
                GL11C.glDisable(0x0BE2);
            }
            depthMask.invoke(mask[b]);
            GL20C.glUniform1f(xAlphaRef, blend[b] ? 0.0039F : 0.1F);
            if (mode[b] == 7) {
                drawQuads(first[b], cnt[b]);
            } else {
                GL11C.glDrawArrays(4, first[b], cnt[b]);
            }
        }
    }

    private static void layout(int stride) throws Throwable {
        final int n = stride == 32 ? 5 : 4;
        GL20C.glVertexAttribPointer(0, 3, 0x1406, false, stride, 0L);
        GL20C.glVertexAttribPointer(1, 2, 0x1406, false, stride, 12L);
        GL20C.glVertexAttribPointer(2, 4, 0x1401, true, stride, 20L);
        GL20C.glVertexAttribPointer(3, 2, 0x1402, false, stride, 24L);
        if (n == 5) {
            GL20C.glVertexAttribPointer(4, 4, 0x1400, true, stride, 28L);
        }
        for (int a = 0; a < n; a++) {
            GL20C.glEnableVertexAttribArray(a);
        }
    }

    private static void fogUniforms(
            int f, int m, int s0, int e0, int d0, int c0, Hitchless.FogSnap fs) throws Throwable {
        GL20C.glUniform1i(f, fs.on ? 1 : 0);
        GL20C.glUniform1i(m, fs.mode);
        GL20C.glUniform1f(s0, fs.start);
        GL20C.glUniform1f(e0, fs.end);
        GL20C.glUniform1f(d0, fs.density);
        GL20C.glUniform3f(c0, fs.r, fs.g, fs.b);
    }

    private static final float[] M12 = new float[12], OUT12 = new float[12];

    private static void mul(float[] a, float[] b, int bo, float[] out) {
        for (int c = 0; c < 4; c++) {
            final float x = b[bo + c * 3], y = b[bo + c * 3 + 1], z = b[bo + c * 3 + 2];
            out[c * 3] = a[0] * x + a[3] * y + a[6] * z + (c == 3 ? a[9] : 0.0F);
            out[c * 3 + 1] = a[1] * x + a[4] * y + a[7] * z + (c == 3 ? a[10] : 0.0F);
            out[c * 3 + 2] = a[2] * x + a[5] * y + a[8] * z + (c == 3 ? a[11] : 0.0F);
        }
    }

    static int drawEntities(
            Tableau.Shadow[] sh,
            int count,
            double[] mv,
            float[] pj,
            double cx,
            double cy,
            double cz,
            double[] pos,
            float[] body,
            float[] head,
            double[] speed,
            double ticks,
            int lightTex,
            Hitchless.FogSnap fog,
            boolean[] drawn,
            double viewYaw,
            int atlasTex,
            long nowC,
            boolean[] gone) {
        if (!ready() || !Legion.on() || ticks > 12000.0) {
            return 0;
        }
        final boolean locked = MODEL_LOCK.tryLock();
        int drew = 0;
        try {
            recF.clear();
            instI.clear();
            cmdI.clear();
            XB.clear();
            xn = 0;
            final int maxRec = 2048;
            final int[] rMesh = new int[maxRec],
                    rCls = new int[maxRec],
                    rPass = new int[maxRec],
                    rOff = new int[maxRec];
            int nr = 0;
            final float[] rot = {
                (float) mv[0],
                (float) mv[1],
                (float) mv[2],
                (float) mv[4],
                (float) mv[5],
                (float) mv[6],
                (float) mv[8],
                (float) mv[9],
                (float) mv[10]
            };
            final long now = System.nanoTime();
            int noRec = 0, noPose = 0, noTex = 0;
            for (int i = 0; i < count; i++) {
                final Tableau.Shadow s = sh[i];
                if (s == null || gone != null && gone[i]) {
                    noRec++;
                    continue;
                }
                final double ex = pos[i * 3] - cx,
                        ey = pos[i * 3 + 1] - cy,
                        ez = pos[i * 3 + 2] - cz;
                System.arraycopy(rot, 0, M12, 0, 9);
                M12[9] = (float) (mv[0] * ex + mv[4] * ey + mv[8] * ez + mv[12]);
                M12[10] = (float) (mv[1] * ex + mv[5] * ey + mv[9] * ez + mv[13]);
                M12[11] = (float) (mv[2] * ex + mv[6] * ey + mv[10] * ez + mv[14]);
                final Legion.Pose p =
                        Tableau.shadowPose(s, ticks, body[i], head[i], speed[i], POSE, null);
                boolean fireNow = s.fire;
                final PacketTrack.Track tr = s.id != 0 ? PacketTrack.get(s.id) : null;
                if (tr != null) {
                    final long sw = tr.swingAt, hu = tr.hurtAt, fl = tr.flagsAt;
                    if (sw > s.at && nowC >= sw) {
                        final double st = (nowC - sw) * 20.0e-9;
                        if (st < s.swingLen) {
                            p.swing = (float) (st / s.swingLen);
                        }
                    }
                    if (hu > s.at && nowC >= hu && nowC - hu < 500_000_000L) {
                        p.overlay = 0.3F;
                    }
                    if (fl > s.at && nowC >= fl) {
                        p.sneak = (tr.flags & 2) != 0;
                        fireNow = (tr.flags & 1) != 0;
                    }
                }
                final float[] data = Legion.data(s.lg);
                if (posed.length < data.length) {
                    posed = new float[data.length * 2];
                }
                if (!Legion.poseShadow(s.lg, M12, p, posed, locked)) {
                    noPose++;
                    continue;
                }
                final int rc = Legion.count(s.lg);
                if (nr + rc > maxRec) {
                    break;
                }
                boolean all = true;
                for (int q = 0; q < rc; q++) {
                    if (Legion.layerOf(Legion.tex(s.lg, q)) < 0
                            || Legion.pass(s.lg, q) == 1 && Float.isNaN(Legion.rate(s.lg, q * 2))) {
                        all = false;
                        break;
                    }
                }
                if (!all) {
                    noTex++;
                    continue;
                }
                int at = 0;
                for (int q = 0; q < rc; q++) {
                    final int mesh = Legion.mesh(s.lg, q);
                    final int len = Legion.HEAD_FLOATS + Legion.meshParts(mesh) * 12;
                    if (recF.position() + len > recF.capacity()) {
                        break;
                    }
                    final long cl = Legion.layerOf(Legion.tex(s.lg, q));
                    mul(M12, posed, at, OUT12);
                    final int off = recF.position();
                    recF.put(OUT12, 0, 12);
                    recF.put(posed, at + 12, len - 12);
                    recF.put(off + 12, s.lu);
                    recF.put(off + 13, s.lv);
                    recF.put(off + 14, (float) (cl & 0xFFFFFFL));
                    recF.put(off + 15, Legion.pass(s.lg, q) == 1 ? 1 : 0);
                    if (Legion.pass(s.lg, q) == 1) {
                        for (int k = 0; k < 2; k++) {
                            final double v =
                                    posed[at + 24 + k]
                                            + (double) Legion.rate(s.lg, q * 2 + k)
                                                    * (now - Legion.time(s.lg));
                            recF.put(off + 24 + k, (float) (v - Math.floor(v)));
                        }
                    }
                    rMesh[nr] = mesh;
                    rCls[nr] = (int) (cl >> 24);
                    rPass[nr] = Legion.pass(s.lg, q) == 1 ? 1 : 0;
                    rOff[nr] = off;
                    nr++;
                    at += len;
                }
                drawn[i] = true;
                drew++;
                if (s.extras != null) {
                    extrasOf(animated(s, nowC));
                }
                if (fireNow) {
                    flames(s, ex, ey, ez, viewYaw);
                }
            }
            if (nr == 0) {
                FIRE.clear();
                if (count > 0 && now - whyAt > 30_000_000_000L) {
                    whyAt = now;
                    Apex.LOG.info(
                            "Hitchless shadow renderer drew none of {} entities: {} without a kept record, {} not posed, {} texture not ready",
                            count,
                            noRec,
                            noPose,
                            noTex);
                }
                return 0;
            }
            final int[] gStart = new int[32],
                    gNum = new int[32],
                    gCls = new int[32],
                    gPass = new int[32];
            int groups = 0, inst = 0;
            for (int pass = 0; pass < 2; pass++) {
                for (int c = 0; c < 16; c++) {
                    final int first = cmdI.position() / 5;
                    int num = 0;
                    for (int r = 0; r < nr; r++) {
                        if (rPass[r] == pass && rCls[r] == c) {
                            instI.put(rOff[r]);
                            cmdI.put(Legion.meshCount(rMesh[r]))
                                    .put(1)
                                    .put(0)
                                    .put(Legion.meshFirst(rMesh[r]))
                                    .put(inst);
                            inst++;
                            num++;
                        }
                    }
                    if (num > 0 && groups < 32) {
                        gStart[groups] = first;
                        gNum[groups] = num;
                        gCls[groups] = c;
                        gPass[groups] = pass;
                        groups++;
                    }
                }
            }
            recBytes.position(0).limit(recF.position() * 4);
            instBytes.position(0).limit(instI.position() * 4);
            cmdBytes.position(0).limit(cmdI.position() * 4);
            GL15C.glBindBuffer(0x90D2, ssbo);
            GL15C.glBufferSubData(0x90D2, 0L, recBytes);
            GL15C.glBindBuffer(0x8892, instBuf);
            GL15C.glBufferSubData(0x8892, 0L, instBytes);
            GL15C.glBindBuffer(0x8F3F, cmdBuf);
            GL15C.glBufferSubData(0x8F3F, 0L, cmdBytes);
            recBytes.clear();
            instBytes.clear();
            cmdBytes.clear();
            GL30C.glBindBufferBase(0x90D2, 0, ssbo);
            GL20C.glUseProgram(progE);
            GL30C.glBindVertexArray(vaoE);
            GL20C.glUniformMatrix4fv(eP, false, pj);
            lights(mv, eL0, eL1);
            fogUniforms(eFog, eFogMode, eFogS, eFogE, eFogD, eFogC, fog);
            GL20C.glUniform1f(eAlphaRef, 0.1F);
            GL13C.glActiveTexture(0x84C1);
            GL11C.glBindTexture(0x0DE1, lightTex);
            GL13C.glActiveTexture(0x84C0);
            GL11C.glDisable(0x0B44);
            GL11C.glEnable(0x0B71);
            for (int g = 0; g < groups; g++) {
                if (gPass[g] == 0) {
                    GL11C.glDisable(0x0BE2);
                    GL11C.glDepthFunc(0x0203);
                    depthMask.invoke(true);
                    GL20C.glUniform1i(eGlint, 0);
                } else {
                    GL11C.glEnable(0x0BE2);
                    GL11C.glBlendFunc(0x0300, 1);
                    GL11C.glDepthFunc(0x0202);
                    depthMask.invoke(false);
                    GL20C.glUniform1i(eGlint, 1);
                }
                GL11C.glBindTexture(0x8C1A, Legion.clsTex(gCls[g]));
                GL43C.glMultiDrawElementsIndirect(4, 0x1403, (long) gStart[g] * 20L, gNum[g], 0);
            }
            GL11C.glBindTexture(0x8C1A, 0);
            GL11C.glDisable(0x0BE2);
            GL11C.glDepthFunc(0x0203);
            depthMask.invoke(true);
            if (xn > 0) {
                XB.flip();
                GL15C.glBindBuffer(0x8892, xVbo);
                GL15C.glBufferSubData(0x8892, 0L, XB);
                XB.clear();
                GL20C.glUseProgram(progX);
                GL30C.glBindVertexArray(vaoX);
                GL20C.glUniformMatrix4fv(xP, false, pj);
                lights(mv, xL0, xL1);
                fogUniforms(xFog, xFogMode, xFogS, xFogE, xFogD, xFogC, fog);
                drawBatches(xFirst, xCount, xTex, xMode, xBlend, xSrc, xDst, xMask, xn);
                GL11C.glDisable(0x0BE2);
                depthMask.invoke(true);
                GL11C.glBindTexture(0x0DE1, 0);
            }
            if (FIRE.position() > 0) {
                final int fb = FIRE.position();
                FIRE.flip();
                GL15C.glBindBuffer(0x8892, fireVbo);
                GL15C.glBufferSubData(0x8892, 0L, FIRE);
                FIRE.clear();
                GL20C.glUseProgram(progP);
                GL30C.glBindVertexArray(vaoF);
                GL20C.glUniformMatrix4fv(pMV, false, floats(mv));
                GL20C.glUniformMatrix4fv(pP, false, pj);
                fogUniforms(pFog, pFogMode, pFogS, pFogE, pFogD, pFogC, fog);
                GL11C.glBindTexture(0x0DE1, atlasTex);
                drawQuads(0, fb / 28);
                GL11C.glBindTexture(0x0DE1, 0);
            }
            GL11C.glDepthFunc(0x0201);
            GL15C.glBindBuffer(0x8F3F, 0);
            GL15C.glBindBuffer(0x8892, 0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
            return drew;
        } catch (Throwable t) {
            fail();
            java.util.Arrays.fill(drawn, 0, count, false);
            Apex.LOG.warn("Hitchless shadow renderer off after an error", t);
            return 0;
        } finally {
            if (locked) {
                MODEL_LOCK.unlock();
            }
        }
    }

    static void drawParticles(
            Parts p,
            double[] mv,
            float[] pj,
            double dx,
            double dy,
            double dz,
            double ticks,
            Hitchless.FogSnap fog,
            int lightTex,
            double camX,
            double camY,
            double camZ) {
        if (p == null
                || !p.valid && p.lvc == 0
                || p.vcount == 0 && p.lvc == 0
                || !ready()
                || ticks > 12000.0) {
            return;
        }
        try {
            final int bytes = p.vcount * 28;
            final int litBytes = ticks < 20.0 ? p.lvc * 28 : 0;
            if (bytes + litBytes > pBytes.capacity()) {
                return;
            }
            pBytes.clear();
            pBytes.put(p.verts, 0, bytes);
            final double P = p.td + ticks;
            for (int i = 0; i < p.n; i++) {
                final int n = (int) Math.floor(P);
                final float frac = (float) (P - n);
                if (n >= p.pLeft[i]) {
                    collapse(p, i);
                    continue;
                }
                if (p.sTick[i] < n && Double.isNaN(p.pCx[i])) {
                    centre(p, i, bytes, camX, camY, camZ);
                }
                while (p.sTick[i] < n && p.sTick[i] < 64) {
                    step(p, i);
                }
                final int j = i * 3;
                final double cxp = p.sPrev[j] + (p.sPos[j] - p.sPrev[j]) * frac,
                        cyp = p.sPrev[j + 1] + (p.sPos[j + 1] - p.sPrev[j + 1]) * frac,
                        czp = p.sPrev[j + 2] + (p.sPos[j + 2] - p.sPrev[j + 2]) * frac;
                final double drawnX = p.s0[j] * (1.0 - p.td),
                        drawnY = p.s0[j + 1] * (1.0 - p.td),
                        drawnZ = p.s0[j + 2] * (1.0 - p.td);
                final float ox = (float) (cxp - drawnX - dx),
                        oy = (float) (cyp - drawnY - dy),
                        oz = (float) (czp - drawnZ - dz);
                for (int v = 0; v < p.pVerts[i]; v++) {
                    final int o = (p.pFirst[i] + v) * 28;
                    if (o + 12 > bytes) {
                        break;
                    }
                    pBytes.putFloat(o, pBytes.getFloat(o) + ox);
                    pBytes.putFloat(o + 4, pBytes.getFloat(o + 4) + oy);
                    pBytes.putFloat(o + 8, pBytes.getFloat(o + 8) + oz);
                }
            }
            if (litBytes > 0) {
                for (int i = 0; i < p.lvc; i++) {
                    final int o = bytes + i * 28;
                    final int src = i * 28;
                    pBytes.position(o);
                    pBytes.put(p.lv, src, 28);
                    pBytes.putFloat(o, pBytes.getFloat(o) - (float) dx);
                    pBytes.putFloat(o + 4, pBytes.getFloat(o + 4) - (float) dy);
                    pBytes.putFloat(o + 8, pBytes.getFloat(o + 8) - (float) dz);
                }
            }
            pBytes.position(0).limit(bytes + litBytes);
            GL15C.glBindBuffer(0x8892, pVbo);
            GL15C.glBufferSubData(0x8892, 0L, pBytes);
            pBytes.clear();
            GL20C.glUseProgram(progP);
            GL30C.glBindVertexArray(vaoP);
            GL20C.glUniformMatrix4fv(pMV, false, floats(mv));
            GL20C.glUniformMatrix4fv(pP, false, pj);
            fogUniforms(pFog, pFogMode, pFogS, pFogE, pFogD, pFogC, fog);
            GL13C.glActiveTexture(0x84C1);
            GL11C.glBindTexture(0x0DE1, lightTex);
            GL13C.glActiveTexture(0x84C0);
            GL11C.glEnable(0x0BE2);
            GL11C.glBlendFunc(0x0302, 0x0303);
            GL11C.glEnable(0x0B71);
            GL11C.glDepthFunc(0x0203);
            for (int b = 0; b < p.batches; b++) {
                GL11C.glBindTexture(0x0DE1, p.bTex[b]);
                depthMask.invoke(p.bMask[b]);
                drawQuads(p.bFirst[b], p.bCount[b]);
            }
            if (litBytes > 0) {
                for (int b = 0; b < p.lnb; b++) {
                    GL11C.glBindTexture(0x0DE1, p.lTex[b]);
                    depthMask.invoke(p.lMask[b]);
                    drawQuads(p.vcount + p.lFirst[b], p.lCount[b]);
                }
            }
            depthMask.invoke(true);
            GL11C.glDisable(0x0BE2);
            GL11C.glDepthFunc(0x0201);
            GL11C.glBindTexture(0x0DE1, 0);
            GL15C.glBindBuffer(0x8892, 0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
        } catch (Throwable t) {
            fail();
            Apex.LOG.warn("Hitchless shadow renderer off after an error", t);
        }
    }

    private static void centre(Parts p, int i, int bytes, double camX, double camY, double camZ) {
        double cx = 0.0, cy = 0.0, cz = 0.0;
        int k = 0;
        final ByteBuffer vb = ByteBuffer.wrap(p.verts).order(ByteOrder.nativeOrder());
        for (int v = 0; v < p.pVerts[i]; v++) {
            final int o = (p.pFirst[i] + v) * 28;
            if (o + 12 > bytes || o + 12 > p.verts.length) {
                break;
            }
            cx += vb.getFloat(o);
            cy += vb.getFloat(o + 4);
            cz += vb.getFloat(o + 8);
            k++;
        }
        if (k == 0) {
            p.pCx[i] = Double.NaN;
            return;
        }
        final int j = i * 3;
        p.pCx[i] = (camX + cx / k - p.s0[j] * (1.0 - p.td));
        p.pCy[i] = (camY + cy / k - p.s0[j + 1] * (1.0 - p.td));
        p.pCz[i] = (camZ + cz / k - p.s0[j + 2] * (1.0 - p.td));
    }

    private static final double[] HIT = new double[6];

    private static boolean solid(double wx, double wy, double wz) {
        try {
            final net.minecraft.client.world.ClientWorld w =
                    net.minecraft.client.Minecraft.getInstance().world;
            if (w == null || wy < 0.0 || wy >= 256.0) {
                return false;
            }
            final net.minecraft.util.math.BlockPos bp =
                    new net.minecraft.util.math.BlockPos(
                            (int) Math.floor(wx), (int) Math.floor(wy), (int) Math.floor(wz));
            final net.minecraft.block.state.BlockState st = w.getBlockState(bp);
            final net.minecraft.util.math.Box b = st.getBlock().getCollisionShape(w, bp, st);
            if (b == null
                    || wx < b.minX
                    || wx > b.maxX
                    || wy < b.minY
                    || wy > b.maxY
                    || wz < b.minZ
                    || wz > b.maxZ) {
                return false;
            }
            HIT[0] = b.minX;
            HIT[1] = b.minY;
            HIT[2] = b.minZ;
            HIT[3] = b.maxX;
            HIT[4] = b.maxY;
            HIT[5] = b.maxZ;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void step(Parts p, int i) {
        final int j = i * 3;
        double x = p.sPos[j], y = p.sPos[j + 1], z = p.sPos[j + 2];
        double vx = p.sVel[j], vy = p.sVel[j + 1], vz = p.sVel[j + 2];
        p.sPrev[j] = x;
        p.sPrev[j + 1] = y;
        p.sPrev[j + 2] = z;
        vy -= 0.04 * p.pGrav[i];
        boolean ground = false;
        final boolean world = !Double.isNaN(p.pCx[i]);
        final double bx = world ? p.pCx[i] : 0.0,
                by = world ? p.pCy[i] : 0.0,
                bz = world ? p.pCz[i] : 0.0;
        if (vy != 0.0) {
            final double ty = y + vy;
            if (world && vy < 0.0 && solid(bx + x, by + ty, bz + z)) {
                y = Math.max(ty, HIT[4] - by);
                ground = true;
                vy = 0.0;
            } else if (world && vy > 0.0 && solid(bx + x, by + ty + 0.2, bz + z)) {
                vy = 0.0;
            } else {
                y = ty;
            }
        }
        if (vx != 0.0) {
            if (world && solid(bx + x + vx + Math.signum(vx) * 0.1, by + y + 0.01, bz + z)) {
                vx = 0.0;
            } else {
                x += vx;
            }
        }
        if (vz != 0.0) {
            if (world && solid(bx + x, by + y + 0.01, bz + z + vz + Math.signum(vz) * 0.1)) {
                vz = 0.0;
            } else {
                z += vz;
            }
        }
        vx *= 0.98;
        vy *= 0.98;
        vz *= 0.98;
        if (ground) {
            vx *= 0.7;
            vz *= 0.7;
        }
        p.sPos[j] = x;
        p.sPos[j + 1] = y;
        p.sPos[j + 2] = z;
        p.sVel[j] = vx;
        p.sVel[j + 1] = vy;
        p.sVel[j + 2] = vz;
        p.sTick[i]++;
    }

    private static void flames(Tableau.Shadow s, double ex, double ey, double ez, double viewYaw) {
        final float[] uv = fireUv;
        final float h = s.width * 1.4F;
        if (uv == null || h <= 0.0F || FIRE.remaining() < 16 * 4 * 28) {
            return;
        }
        final double a = Math.toRadians(-viewYaw), ca = Math.cos(a), sa = Math.sin(a);
        float k = s.height / h, l = s.feet, w = 0.5F, m = 0.0F;
        final float zoff = -0.3F + (int) k * 0.02F;
        int n = 0;
        while (k > 0.0F && n < 16) {
            final int o = (n % 2) * 4;
            float u0 = uv[o], v0 = uv[o + 1], u1 = uv[o + 2], v1 = uv[o + 3];
            if (n / 2 % 2 == 0) {
                final float t = u1;
                u1 = u0;
                u0 = t;
            }
            final float[][] q = {
                {w, -l, u1, v1}, {-w, -l, u0, v1}, {-w, 1.4F - l, u0, v0}, {w, 1.4F - l, u1, v0}
            };
            for (float[] v : q) {
                final double lx = v[0], ly = v[1], lz = m + zoff;
                FIRE.putFloat((float) (ex + h * (lx * ca + lz * sa)));
                FIRE.putFloat((float) (ey + h * ly));
                FIRE.putFloat((float) (ez + h * (-lx * sa + lz * ca)));
                FIRE.putFloat(v[2]);
                FIRE.putFloat(v[3]);
                FIRE.put((byte) -1).put((byte) -1).put((byte) -1).put((byte) -1);
                FIRE.putShort((short) 240).putShort((short) 240);
            }
            k -= 0.45F;
            l -= 0.45F;
            w *= 0.9F;
            m += 0.03F;
            n++;
        }
    }

    private static final float[] XA = new float[12], XT = new float[12];

    private static void extrasOf(Extras e) {
        final float[] head = Legion.shadowHead(),
                arm = Legion.shadowArm(),
                turn = Legion.shadowTurn();
        final ByteBuffer src = ByteBuffer.wrap(e.v).order(ByteOrder.nativeOrder());
        for (int b = 0; b < e.nb && xn < xFirst.length; b++) {
            final int count = e.bCount[b];
            if (XB.remaining() < count * 32) {
                return;
            }
            final float[] att = e.bAtt[b] == 1 ? head : e.bAtt[b] == 2 ? arm : null;
            if (att != null) {
                if (turn != null) {
                    mul(turn, att, 0, XT);
                } else {
                    System.arraycopy(att, 0, XT, 0, 12);
                }
            } else if (turn != null) {
                System.arraycopy(turn, 0, XT, 0, 12);
            } else {
                java.util.Arrays.fill(XT, 0.0F);
                XT[0] = XT[4] = XT[8] = 1.0F;
            }
            mul(M12, XT, 0, XA);
            xFirst[xn] = XB.position() / 32;
            xCount[xn] = count;
            xTex[xn] = e.bTex[b];
            xMode[xn] = e.bMode[b];
            xBlend[xn] = e.bBlend[b];
            xSrc[xn] = e.bSrc[b];
            xDst[xn] = e.bDst[b];
            xMask[xn] = e.bMask[b];
            xn++;
            for (int i = 0; i < count; i++) {
                final int o = (e.bFirst[b] + i) * 32;
                final float x = src.getFloat(o), y = src.getFloat(o + 4), z = src.getFloat(o + 8);
                XB.putFloat(XA[0] * x + XA[3] * y + XA[6] * z + XA[9]);
                XB.putFloat(XA[1] * x + XA[4] * y + XA[7] * z + XA[10]);
                XB.putFloat(XA[2] * x + XA[5] * y + XA[8] * z + XA[11]);
                XB.putFloat(src.getFloat(o + 12));
                XB.putFloat(src.getFloat(o + 16));
                XB.putInt(src.getInt(o + 20));
                XB.putShort(src.getShort(o + 24));
                XB.putShort(src.getShort(o + 26));
                final float nx = src.get(o + 28) / 127.0F,
                        ny = src.get(o + 29) / 127.0F,
                        nz = src.get(o + 30) / 127.0F;
                XB.put(
                        (byte)
                                Math.round(
                                        Math.max(
                                                        -1.0F,
                                                        Math.min(
                                                                1.0F,
                                                                XA[0] * nx
                                                                        + XA[3] * ny
                                                                        + XA[6] * nz))
                                                * 127.0F));
                XB.put(
                        (byte)
                                Math.round(
                                        Math.max(
                                                        -1.0F,
                                                        Math.min(
                                                                1.0F,
                                                                XA[1] * nx
                                                                        + XA[4] * ny
                                                                        + XA[7] * nz))
                                                * 127.0F));
                XB.put(
                        (byte)
                                Math.round(
                                        Math.max(
                                                        -1.0F,
                                                        Math.min(
                                                                1.0F,
                                                                XA[2] * nx
                                                                        + XA[5] * ny
                                                                        + XA[8] * nz))
                                                * 127.0F));
                XB.put(src.get(o + 31));
            }
        }
    }

    private static void collapse(Parts p, int i) {
        for (int v = 0; v < p.pVerts[i]; v++) {
            final int o = (p.pFirst[i] + v) * 28;
            if (o + 28 <= pBytes.capacity()) {
                pBytes.put(o + 23, (byte) 0);
            }
        }
    }

    private static int quadEbo;

    private static void drawQuads(int first, int count) throws Throwable {
        if (quadEbo == 0) {
            quadEbo = (int) GL15C.glGenBuffers();
            final ByteBuffer ix =
                    ByteBuffer.allocateDirect(65536 / 4 * 6 * 4).order(ByteOrder.nativeOrder());
            for (int q = 0; q < 65536 / 4; q++) {
                final int b0 = q * 4;
                ix.putInt(b0)
                        .putInt(b0 + 1)
                        .putInt(b0 + 2)
                        .putInt(b0)
                        .putInt(b0 + 2)
                        .putInt(b0 + 3);
            }
            ix.flip();
            GL15C.glBindBuffer(0x8893, quadEbo);
            GL15C.glBufferData(0x8893, (long) ix.capacity(), 0x88E4);
            GL15C.glBufferSubData(0x8893, 0L, ix);
        }
        GL15C.glBindBuffer(0x8893, quadEbo);
        if (drawElemBase == null) {
            drawElemBase =
                    h(
                            "GL32C",
                            "glDrawElementsBaseVertex",
                            void.class,
                            int.class,
                            int.class,
                            int.class,
                            long.class,
                            int.class);
        }
        for (int start = 0; start < count; start += 65536) {
            final int c = Math.min(65536, count - start) / 4 * 4;
            drawElemBase.invoke(4, c / 4 * 6, 0x1405, 0L, first + start);
        }
    }

    private static MethodHandle drawElemBase;
}
