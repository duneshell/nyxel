package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.IdentityHashMap;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBBufferStorage;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GL44;
import org.lwjgl.opengl.GLContext;

public final class Legion {
    private Legion() {}

    private static final int HEAD = 28;
    private static final int MAXPARTS = 48,
            MAXMESH = 3072,
            MAXCLS = 16,
            MAXFLOATS = 1 << 18,
            MAXN = 8192,
            MAXCMD = 1024;
    private static final int REC_BYTES = MAXFLOATS * 4,
            INT_BYTES = MAXN * 4,
            CMD_BYTES = MAXCMD * 20;
    private static final int REGION = REC_BYTES + INT_BYTES + CMD_BYTES, RING = 128;
    private static boolean tried, ok, failed, active, persistent;

    public static void warmup() {
        if (!tried && ApexConfig.entityLegion) {
            tried = true;
            try {
                init();
                ok = true;
            } catch (Throwable t) {
                ok = false;
                Apex.LOG.warn("LEGION unavailable, entities use the CPU engine: {}", t.toString());
            }
        }
    }

    private static int prog, vao, meshVbo, ring;
    private static int uFog, uFogMode, uAlpha, uAlphaRef, uTex, uLight;
    private static final long MESH_CAP = 96L << 20;
    private static final int VERT = 32, MAXQUADS = 9216;

    /**
     * Mesh vertex attributes: index, components, GL type, normalized, byte offset. Every offset is
     * a multiple of 4 (P0.7). Attribute 4 is the per-instance record index.
     */
    static final int[][] MESH_ATTRIBS = {
        {0, 3, 5126, 0, 0},
        {1, 2, 5126, 0, 12},
        {2, 4, 36255, 1, 20},
        {3, 4, 5121, 0, 24},
        {5, 4, 5121, 1, 28}
    };

    private static int ebo;

    private static ByteBuffer mapped;
    private static final ByteBuffer[] rbRec = new ByteBuffer[RING],
            rbInt = new ByteBuffer[RING],
            rbCmd = new ByteBuffer[RING];
    private static final FloatBuffer[] fRec = new FloatBuffer[RING];
    private static final IntBuffer[] iInt = new IntBuffer[RING], iCmd = new IntBuffer[RING];
    private static final long[] fence = new long[RING];
    private static final long[] ffMark = new long[RING];
    private static int region = -1;

    private static final IdentityHashMap<Object, Integer> MESH = new IdentityHashMap<>();
    private static final int[] meshFirst = new int[MAXMESH],
            meshCount = new int[MAXMESH],
            meshParts = new int[MAXMESH],
            meshLod = new int[MAXMESH];
    private static int meshes, meshVerts;

    private static final float[] rec = new float[MAXFLOATS];
    private static final int[] recOff = new int[MAXN],
            recMesh = new int[MAXN],
            recCls = new int[MAXN],
            recPass = new int[MAXN];
    private static final int[] recTex = new int[MAXN];
    private static int n, recEnd;
    private static final float[] recPar = new float[MAXN * 6];
    private static final long[] recHid = new long[MAXN];
    private static final byte[] recAtt = new byte[MAXN];
    private static final Object[] meshModel = new Object[MAXMESH];
    public static int attach;

    public static final class Cached {
        int count;
        int[] mesh, tex, pass;
        float[] data;
        boolean glint;
        float[] rate;
        long t;
        float[] par;
        long[] hid;
        byte[] att;
        int still;
        final float[] stillKey = new float[11];
        float[] stillData;
        boolean stillHave;
        float[] rlData;
        long rlAt;
        final float[] rlKey = new float[7];

        boolean stillPose() {
            if (still == 0) {
                still = 1;
                for (int i = 0; i < count; i++) {
                    if (par[i * 6 + 5] == 0.0F
                            || att[i] != 0
                            || meshLod[mesh[i]] >= 0
                            || !EntityEngine.hFree(meshModel[mesh[i]])) {
                        still = 2;
                        break;
                    }
                }
            }
            return still == 1;
        }

        public boolean allPosable() {
            for (int i = 0; i < count; i++) {
                if (par[i * 6 + 5] == 0.0F && (att[i] == 1 || att[i] == 2)) {
                    continue;
                }
                if (par[i * 6 + 5] == 0.0F
                        || att[i] != 0
                        || EntityEngine.posable(meshModel[mesh[i]]) == 0) {
                    return false;
                }
            }
            return true;
        }

        public boolean sameModel() {
            Class<?> k = null;
            for (int i = 0; i < count; i++) {
                if (par[i * 6 + 5] == 0.0F && (att[i] == 1 || att[i] == 2)) {
                    continue;
                }
                final Object o = meshModel[mesh[i]];
                if (o == null) {
                    return false;
                }
                final Class<?> m =
                        o.getClass() == net.minecraft.client.render.model.entity.SheepFurModel.class
                                ? net.minecraft.client.render.model.entity.SheepModel.class
                                : o.getClass();
                if (k == null) {
                    k = m;
                } else if (k != m) {
                    return false;
                }
            }
            return true;
        }

        public float[] bodyArgs() {
            for (int i = 0; i < count; i++) {
                if (att[i] == 0
                        && pass[i] == 0
                        && par[i * 6 + 5] != 0.0F
                        && EntityEngine.posable(meshModel[mesh[i]]) != 0) {
                    return java.util.Arrays.copyOfRange(par, i * 6, i * 6 + 6);
                }
            }
            return null;
        }

        boolean sameShape(Cached o) {
            return o != null
                    && o.count == count
                    && java.util.Arrays.equals(o.mesh, mesh)
                    && java.util.Arrays.equals(o.pass, pass)
                    && java.util.Arrays.equals(o.tex, tex);
        }

        void measure(Cached before) {
            rate = new float[count * 2];
            final double dt = t - before.t;
            int at = 0;
            for (int i = 0; i < count; i++) {
                if (pass[i] == 1 && dt > 0) {
                    for (int k = 0; k < 2; k++) {
                        double d = data[at + 24 + k] - before.data[at + 24 + k];
                        d -= Math.rint(d);
                        rate[i * 2 + k] = (float) (d / dt);
                    }
                }
                at += HEAD + meshParts[mesh[i]] * 12;
            }
        }
    }

    private static final IdentityHashMap<Object, int[]> ITEM_MESH = new IdentityHashMap<>();
    private static Object itemBase;
    private static final int[] NO_ITEM = new int[0];

    private static int[] buildItem(BakedModel model) {
        final java.util.TreeMap<Integer, java.util.ArrayList<BakedQuad>> byTint =
                new java.util.TreeMap<>();
        for (int d = 0; d < 7; d++) {
            final java.util.List<BakedQuad> list =
                    d < 6 ? model.getQuads(Direction.values()[d]) : model.getQuads();
            for (int i = 0, k = list.size(); i < k; i++) {
                final BakedQuad q = list.get(i);
                final Integer t = q.hasTint() ? q.getTintIndex() : -1;
                java.util.ArrayList<BakedQuad> l = byTint.get(t);
                if (l == null) {
                    l = new java.util.ArrayList<>();
                    byTint.put(t, l);
                }
                l.add(q);
            }
        }
        if (byTint.isEmpty() || byTint.size() > 4) {
            return NO_ITEM;
        }
        final int[] out = new int[byTint.size() * 2];
        int o = 0;
        for (java.util.Map.Entry<Integer, java.util.ArrayList<BakedQuad>> en : byTint.entrySet()) {
            final java.util.ArrayList<BakedQuad> l = en.getValue();
            final float[] p = new float[l.size() * 32];
            for (int i = 0; i < l.size(); i++) {
                final BakedQuad q = l.get(i);
                final int[] v = q.getVertices();
                final int f = q.getFace().getId();
                for (int j = 0; j < 4; j++) {
                    final int w = i * 32 + j * 8;
                    p[w] = Float.intBitsToFloat(v[j * 7]);
                    p[w + 1] = Float.intBitsToFloat(v[j * 7 + 1]);
                    p[w + 2] = Float.intBitsToFloat(v[j * 7 + 2]);
                    p[w + 3] = Float.intBitsToFloat(v[j * 7 + 4]);
                    p[w + 4] = Float.intBitsToFloat(v[j * 7 + 5]);
                    p[w + 5] = AoMath.DX[f];
                    p[w + 6] = AoMath.DY[f];
                    p[w + 7] = AoMath.DZ[f];
                }
            }
            final int mesh = addParts(new float[][] {p}, -1);
            if (mesh < 0) {
                return NO_ITEM;
            }
            out[o++] = en.getKey();
            out[o++] = mesh;
        }
        return out;
    }

    public static boolean itemQueue(BakedModel model, int color, ItemStack stack) {
        final boolean took = itemQueue0(model, color, stack);
        if (!took && Tableau.capturing) {
            itemMiss++;
        }
        return took;
    }

    private static final float[] ITEM_MV = new float[12], ITEM_TM = new float[6];
    static int itemMiss;

    static String rejState() {
        return "state " + rej[0] + "/" + rej[1] + "/" + rej[2] + "/" + rej[3] + " item " + itemMiss;
    }

    private static int[] forced;

    public static int[] quadMesh(float[] p) {
        final int m = addParts(new float[][] {p}, -1);
        return m < 0 ? NO_ITEM : new int[] {-1, m};
    }

    public static boolean meshQueue(int[] g, int color) {
        if (g == null || g.length == 0) {
            return false;
        }
        forced = g;
        try {
            return itemQueue0(null, color, null);
        } finally {
            forced = null;
        }
    }

    private static float blkF = -1.0F, blkG, blkH, blkI;

    public static boolean blockQueue(BakedModel model, float f, float g, float h, float i) {
        blkF = f;
        blkG = g;
        blkH = h;
        blkI = i;
        try {
            return itemQueue0(model, -1, null);
        } finally {
            blkF = -1.0F;
        }
    }

    private static boolean itemQueue0(BakedModel model, int color, ItemStack stack) {
        if (!active || failed || model == null && forced == null || StreamVbo.compileDepth > 0) {
            return false;
        }
        try {
            if (LegionState.unit != 0
                    || !flatMode && (!LegionState.tex0On || LegionState.tex0 <= 0)
                    || LegionState.tex2On && !cpuMode) {
                return false;
            }
            final int pass;
            if (lineMode) {
                if (LegionState.depthFunc != 515 || !LegionState.depthMask || LegionState.blend) {
                    return false;
                }
                pass = 7;
            } else if (perVertexLight) {
                if (!LegionState.blend
                        || LegionState.blendSrc != 774
                        || LegionState.blendDst != 768
                        || LegionState.depthFunc != 515
                        || !LegionState.depthMask
                        || !LegionState.tex0On
                        || LegionState.tex0 <= 0) {
                    return false;
                }
                pass = 8;
            } else if ((LegionState.lighting || vertexColours)
                    && LegionState.depthFunc == 515
                    && LegionState.depthMask
                    && !LegionState.blend) {
                pass = cpuMode && LegionState.cull ? 2 : 0;
            } else if (LegionState.lighting
                    && LegionState.depthFunc == 515
                    && LegionState.depthMask
                    && LegionState.blendSrc == 770
                    && LegionState.blendDst == 771) {
                pass = 5;
            } else if (vertexColours
                    && !LegionState.lighting
                    && LegionState.blend
                    && LegionState.blendSrc == 770
                    && LegionState.blendDst == 771
                    && LegionState.depthFunc == 515
                    && !LegionState.depthMask) {
                pass = 6;
            } else if (!LegionState.lighting
                    && LegionState.blend
                    && LegionState.blendSrc == 768
                    && LegionState.blendDst == 1
                    && LegionState.depthFunc == 514
                    && !LegionState.depthMask
                    && model != null
                    && itemBase == model) {
                pass = 1;
            } else {
                return false;
            }
            if (stack != null && stack.getItem() != null) {
                final int id = net.minecraft.item.Item.getId(stack.getItem());
                if (id == 95 || id == 160 || id == 79 || id == 165) {
                    return false;
                }
            }
            int[] g = forced != null ? forced : ITEM_MESH.get(model);
            if (g == null) {
                g = buildItem(model);
                ITEM_MESH.put(model, g);
            }
            final int cnt = g.length / 2;
            if (cnt == 0 || n + cnt > MAXN || recEnd + cnt * (HEAD + 12) > MAXFLOATS) {
                return false;
            }
            final long cl = flatMode ? 0L : layerFor(LegionState.tex0);
            if (cl < 0) {
                return false;
            }
            MatrixMirror.modelview(mvBuf);
            final float[] mv = ITEM_MV;
            mv[0] = mvBuf.get(0);
            mv[1] = mvBuf.get(1);
            mv[2] = mvBuf.get(2);
            mv[3] = mvBuf.get(4);
            mv[4] = mvBuf.get(5);
            mv[5] = mvBuf.get(6);
            mv[6] = mvBuf.get(8);
            mv[7] = mvBuf.get(9);
            mv[8] = mvBuf.get(10);
            mv[9] = mvBuf.get(12);
            mv[10] = mvBuf.get(13);
            mv[11] = mvBuf.get(14);
            final float[] tm = ITEM_TM;
            java.util.Arrays.fill(tm, 0.0F);
            if (pass == 1) {
                mvBuf.clear();
                MatrixMirror.texture(mvBuf);
                tm[0] = mvBuf.get(0);
                tm[1] = mvBuf.get(1);
                tm[2] = mvBuf.get(4);
                tm[3] = mvBuf.get(5);
                tm[4] = mvBuf.get(12);
                tm[5] = mvBuf.get(13);
            }
            mvBuf.clear();
            final float[] r = rec;
            for (int i = 0; i < cnt; i++) {
                final int tint = g[i * 2], mesh = g[i * 2 + 1];
                int c = color;
                if (blkF >= 0.0F) {
                    final float cr = tint >= 0 ? blkG * blkF : blkF,
                            cg = tint >= 0 ? blkH * blkF : blkF,
                            cb = tint >= 0 ? blkI * blkF : blkF;
                    c =
                            0xFF000000
                                    | (Math.min(255, (int) (cr * 255.0F + 0.5F)) << 16)
                                    | (Math.min(255, (int) (cg * 255.0F + 0.5F)) << 8)
                                    | Math.min(255, (int) (cb * 255.0F + 0.5F));
                } else if (color == -1 && tint >= 0 && stack != null && stack.getItem() != null) {
                    c = stack.getItem().getDisplayColor(stack, tint) | 0xFF000000;
                }
                final int base = recEnd;
                System.arraycopy(mv, 0, r, base, 12);
                r[base + 12] = LegionState.lu;
                r[base + 13] = LegionState.lv;
                r[base + 14] = (int) (cl & 0xFFFFFFL);
                r[base + 15] = pass == 1 ? 1 : pass == 7 || flatMode ? 3 : 0;
                r[base + 16] = ((c >> 16) & 255) / 255.0F;
                r[base + 17] = ((c >> 8) & 255) / 255.0F;
                r[base + 18] = (c & 255) / 255.0F;
                r[base + 19] = (c >>> 24) / 255.0F;
                System.arraycopy(tm, 0, r, base + 20, 6);
                r[base + 23] = pass != 1 && cpuOverlay ? ovPacked() : tm[3];
                r[base + 26] = cpuOverlay && pass != 1 ? ovAmount() : 0.0F;
                r[base + 27] = perVertexLight ? 2.0F : vertexColours ? 1.0F : 0.0F;
                java.util.Arrays.fill(r, base + HEAD, base + HEAD + 12, 0.0F);
                r[base + HEAD] = 1.0F;
                r[base + HEAD + 5] = 1.0F;
                r[base + HEAD + 10] = 1.0F;
                recOff[n] = base;
                recMesh[n] = mesh;
                recCls[n] = (int) (cl >> 24);
                recPass[n] = pass;
                recTex[n] = LegionState.tex0;
                java.util.Arrays.fill(recPar, n * 6, n * 6 + 6, 0.0F);
                recHid[n] = 0L;
                recAtt[n] = (byte) attach;
                recEnd += HEAD + 12;
                n++;
            }
            if (pass == 0 || pass == 5) {
                itemBase = model;
            }
            baseOk = false;
            return true;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("LEGION switched off, entities use the CPU engine", t);
            return false;
        }
    }

    private static final long[] tmpLayer = new long[48];

    public static boolean on() {
        return active && !failed;
    }

    public static int queued() {
        return n;
    }

    private static void mul(float[] a, float[] b, int bo, float[] out, int oo) {
        for (int c = 0; c < 4; c++) {
            final float x = b[bo + c * 3], y = b[bo + c * 3 + 1], z = b[bo + c * 3 + 2];
            out[oo + c * 3] = a[0] * x + a[3] * y + a[6] * z + (c == 3 ? a[9] : 0.0F);
            out[oo + c * 3 + 1] = a[1] * x + a[4] * y + a[7] * z + (c == 3 ? a[10] : 0.0F);
            out[oo + c * 3 + 2] = a[2] * x + a[5] * y + a[8] * z + (c == 3 ? a[11] : 0.0F);
        }
    }

    public static Cached capture(int n0, float[] inv) {
        if (!active || failed || n0 < 0 || n <= n0 || n - n0 > tmpLayer.length) {
            return null;
        }
        int total = 0;
        for (int q = n0; q < n; q++) {
            total += HEAD + meshParts[recMesh[q]] * 12;
        }
        final Cached c = new Cached();
        c.count = n - n0;
        c.mesh = new int[c.count];
        c.tex = new int[c.count];
        c.pass = new int[c.count];
        c.t = System.nanoTime();
        c.data = new float[total];
        c.par = java.util.Arrays.copyOfRange(recPar, n0 * 6, n * 6);
        c.hid = java.util.Arrays.copyOfRange(recHid, n0, n);
        c.att = java.util.Arrays.copyOfRange(recAtt, n0, n);
        int at = 0;
        final float[] m = new float[12];
        for (int q = n0; q < n; q++) {
            final int len = HEAD + meshParts[recMesh[q]] * 12;
            System.arraycopy(rec, recOff[q], c.data, at, len);
            mul(inv, rec, recOff[q], m, 0);
            System.arraycopy(m, 0, c.data, at, 12);
            c.mesh[q - n0] = recMesh[q];
            c.tex[q - n0] = recTex[q];
            c.pass[q - n0] = recPass[q];
            if (recPass[q] == 1) {
                c.glint = true;
            }
            at += len;
        }
        return c;
    }

    public static boolean requeue(Cached c, float[] m, float lu, float lv, long now) {
        return requeue(c, c == null ? null : c.data, m, lu, lv, now);
    }

    private static boolean requeue(
            Cached c, float[] data, float[] m, float lu, float lv, long now) {
        if (!active
                || failed
                || c == null
                || c.glint && c.rate == null
                || n + c.count > MAXN
                || recEnd + data.length > MAXFLOATS) {
            return false;
        }
        try {
            for (int i = 0; i < c.count; i++) {
                final long cl = layerFor(c.tex[i]);
                if (cl < 0) {
                    return false;
                }
                tmpLayer[i] = cl;
            }
            int at = 0;
            for (int i = 0; i < c.count; i++) {
                final int mesh = c.mesh[i];
                final int len = HEAD + meshParts[mesh] * 12;
                final int base = recEnd;
                System.arraycopy(data, at, rec, base, len);
                mul(m, data, at, rec, base);
                rec[base + 12] = lu;
                rec[base + 13] = lv;
                rec[base + 14] = (int) (tmpLayer[i] & 0xFFFFFFL);
                rec[base + 15] = c.pass[i] == 1 ? 1 : c.pass[i] == 4 ? data[at + 15] : 0;
                if (c.pass[i] == 1) {
                    for (int k = 0; k < 2; k++) {
                        final double v =
                                data[at + 24 + k] + (double) c.rate[i * 2 + k] * (now - c.t);
                        rec[base + 24 + k] = (float) (v - Math.floor(v));
                    }
                }
                recOff[n] = base;
                recMesh[n] = mesh;
                recCls[n] = (int) (tmpLayer[i] >> 24);
                recPass[n] = c.pass[i];
                recTex[n] = c.tex[i];
                java.util.Arrays.fill(recPar, n * 6, n * 6 + 6, 0.0F);
                recHid[n] = 0L;
                recAtt[n] = 0;
                recEnd += len;
                n++;
                at += len;
            }
            baseOk = false;
            return true;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("LEGION switched off, entities use the CPU engine", t);
            return false;
        }
    }

    private static final FloatBuffer mvBuf = BufferUtils.createFloatBuffer(16);
    private static ByteBuffer scratch;

    private static ByteBuffer scratch(int bytes) {
        if (scratch == null || scratch.capacity() < bytes) {
            scratch =
                    ByteBuffer.allocateDirect(Math.max(bytes, 65536) * 2)
                            .order(ByteOrder.nativeOrder());
        }
        scratch.clear();
        return scratch;
    }

    public static final class Pose {
        public float df;
        public float g, h, i, j;
        public float swing;
        public int rightItem;
        public boolean baby;
        public float bodyDelta;
        public float overlay;
        public net.minecraft.entity.Entity entity;
        public boolean sneak, ride, aim;
        public float pt;
        public boolean usePre;
        public final float[] pre = new float[12];
    }

    private static float[] posed = new float[4096];
    private static final float[] pTmp = new float[MAXPARTS * 12],
            pA = new float[12],
            pB = new float[12],
            pC = new float[12];
    private static final float[] cHead = new float[12], cArm = new float[12], ry = new float[12];
    private static final float[] pKey = new float[11];

    private static void rowToCol(float[] src, int o, float[] out) {
        for (int r = 0; r < 3; r++) {
            out[r] = src[o + r * 4];
            out[3 + r] = src[o + r * 4 + 1];
            out[6 + r] = src[o + r * 4 + 2];
            out[9 + r] = src[o + r * 4 + 3];
        }
    }

    private static boolean inv(float[] m, float[] o) {
        final float a = m[0],
                b = m[3],
                c = m[6],
                d = m[1],
                e = m[4],
                f = m[7],
                g = m[2],
                h = m[5],
                i = m[8];
        final float A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
        final float det = a * A + b * B + c * C;
        if (Math.abs(det) < 1.0e-20F) {
            return false;
        }
        final float s = 1.0F / det;
        final float r00 = A * s, r01 = -(b * i - c * h) * s, r02 = (b * f - c * e) * s;
        final float r10 = B * s, r11 = (a * i - c * g) * s, r12 = -(a * f - c * d) * s;
        final float r20 = C * s, r21 = -(a * h - b * g) * s, r22 = (a * e - b * d) * s;
        o[0] = r00;
        o[1] = r10;
        o[2] = r20;
        o[3] = r01;
        o[4] = r11;
        o[5] = r21;
        o[6] = r02;
        o[7] = r12;
        o[8] = r22;
        o[9] = -(r00 * m[9] + r01 * m[10] + r02 * m[11]);
        o[10] = -(r10 * m[9] + r11 * m[10] + r12 * m[11]);
        o[11] = -(r20 * m[9] + r21 * m[10] + r22 * m[11]);
        return true;
    }

    private static boolean under(
            float[] data,
            int bAt,
            int part,
            float[] newParts,
            float[] out,
            float[] tA,
            float[] tB,
            float[] tC) {
        rowToCol(data, bAt + HEAD + part * 12, tA);
        rowToCol(newParts, part * 12, tB);
        if (!inv(tA, tC)) {
            return false;
        }
        mul(tB, tC, 0, tA, 0);
        System.arraycopy(data, bAt, tB, 0, 12);
        if (!inv(tB, tC)) {
            return false;
        }
        mul(tA, tC, 0, out, 0);
        mul(tB, out, 0, tA, 0);
        System.arraycopy(tA, 0, out, 0, 12);
        return true;
    }

    public static boolean requeuePosed(Cached c, float[] m, float lu, float lv, long now, Pose p) {
        if (!active || failed || c == null || c.par == null) {
            return false;
        }
        if (posed.length < c.data.length) {
            posed = new float[c.data.length * 2];
        }
        final long per =
                p.entity == net.minecraft.client.Minecraft.getInstance().player ? 0L : poseNs;
        if (per > 0L) {
            final long t = System.nanoTime();
            final float[] k = rKey;
            k[0] = p.rightItem;
            k[1] = p.baby ? 1.0F : 0.0F;
            k[2] = p.sneak ? 1.0F : 0.0F;
            k[3] = p.aim ? 1.0F : 0.0F;
            k[4] = p.overlay;
            k[5] = p.usePre ? 1.0F : 0.0F;
            k[6] = p.swing != 0.0F ? 1.0F : 0.0F;
            if (c.rlData != null
                    && c.rlData.length >= c.data.length
                    && t - c.rlAt < per
                    && java.util.Arrays.equals(c.rlKey, k)) {
                return requeue(c, c.rlData, m, lu, lv, now);
            }
            if (!poseInto(c, m, p, posed)) {
                return false;
            }
            if (c.rlData == null || c.rlData.length < c.data.length) {
                c.rlData = new float[c.data.length];
            }
            System.arraycopy(posed, 0, c.rlData, 0, c.data.length);
            System.arraycopy(k, 0, c.rlKey, 0, 7);
            c.rlAt = t;
            return requeue(c, posed, m, lu, lv, now);
        }
        return poseInto(c, m, p, posed) && requeue(c, posed, m, lu, lv, now);
    }

    public static volatile long poseNs = Long.getLong("nyxel.poseNs", 8_000_000L);
    private static final float[] rKey = new float[7];

    static boolean poseInto(Cached c, float[] m, Pose p, float[] d) {
        if (c == null || c.par == null || d.length < c.data.length) {
            return false;
        }
        try {
            final boolean still = c.stillPose();
            if (still) {
                final float[] k = c.stillKey;
                final float[] now = pKey;
                now[0] = p.df;
                now[1] = p.g;
                now[2] = p.i;
                now[3] = p.j;
                now[4] = p.swing;
                now[5] = p.rightItem;
                now[6] = p.baby ? 1.0F : 0.0F;
                now[7] = p.sneak ? 1.0F : 0.0F;
                now[8] = p.aim ? 1.0F : 0.0F;
                now[9] = p.overlay;
                now[10] = p.bodyDelta;
                if (c.stillHave && java.util.Arrays.equals(k, now)) {
                    System.arraycopy(c.stillData, 0, d, 0, c.data.length);
                    return true;
                }
            }
            System.arraycopy(c.data, 0, d, 0, c.data.length);
            int at = 0, bodyAt = -1, bodyMesh = -1;
            boolean headOk = false, armOk = false;
            for (int q = 0; q < c.count; q++) {
                final int mesh = c.mesh[q];
                final int parts = meshParts[mesh];
                final int len = HEAD + parts * 12;
                final int po = q * 6;
                final Object model = meshModel[mesh];
                if (c.par[po + 5] != 0.0F && c.att[q] == 0 && EntityEngine.posable(model) != 0) {
                    EntityEngine.posePt = p.pt;
                    final int got =
                            EntityEngine.bonesFor(
                                    model,
                                    p.entity,
                                    c.par[po] + p.df,
                                    p.g,
                                    p.h,
                                    p.i,
                                    p.j,
                                    c.par[po + 5],
                                    p.swing,
                                    p.rightItem,
                                    p.baby,
                                    p.sneak,
                                    p.aim,
                                    pTmp,
                                    0);
                    if (got != parts) {
                        return false;
                    }
                    if (bodyAt < 0
                            && c.pass[q] != 1
                            && model
                                    instanceof
                                    net.minecraft.client.render.model.entity.HumanoidModel) {
                        bodyAt = at;
                        bodyMesh = mesh;
                        headOk = under(c.data, at, 0, pTmp, cHead, pA, pB, pC);
                        armOk = under(c.data, at, 2, pTmp, cArm, pA, pB, pC);
                    }
                    final long hid = c.hid[q];
                    for (int k = 0; k < parts; k++) {
                        final int o = at + HEAD + k * 12;
                        if (k < 64 && (hid & (1L << k)) != 0) {
                            java.util.Arrays.fill(d, o, o + 12, 0.0F);
                        } else {
                            System.arraycopy(pTmp, k * 12, d, o, 12);
                        }
                    }
                    if (c.pass[q] != 1 && c.pass[q] != 4) {
                        d[at + 26] = p.overlay;
                    }
                }
                at += len;
            }
            at = 0;
            for (int q = 0; q < c.count; q++) {
                final int len = HEAD + meshParts[c.mesh[q]] * 12;
                final int a = c.att[q];
                if (a != 0) {
                    if (bodyAt < 0 || a == 1 && !headOk || a == 2 && !armOk) {
                        return false;
                    }
                    mul(a == 1 ? cHead : cArm, c.data, at, pA, 0);
                    System.arraycopy(pA, 0, d, at, 12);
                }
                at += len;
            }
            if (p.usePre) {
                at = 0;
                for (int q = 0; q < c.count; q++) {
                    final int len = HEAD + meshParts[c.mesh[q]] * 12;
                    mul(p.pre, d, at, pA, 0);
                    System.arraycopy(pA, 0, d, at, 12);
                    at += len;
                }
            } else if (p.bodyDelta != 0.0F) {
                final double rad = Math.toRadians(p.bodyDelta);
                final float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);
                java.util.Arrays.fill(ry, 0.0F);
                ry[0] = cs;
                ry[2] = -sn;
                ry[4] = 1.0F;
                ry[6] = sn;
                ry[8] = cs;
                at = 0;
                for (int q = 0; q < c.count; q++) {
                    final int len = HEAD + meshParts[c.mesh[q]] * 12;
                    mul(ry, d, at, pA, 0);
                    System.arraycopy(pA, 0, d, at, 12);
                    at += len;
                }
            }
            if (still) {
                System.arraycopy(pKey, 0, c.stillKey, 0, 11);
                if (c.stillData == null || c.stillData.length != c.data.length) {
                    c.stillData = new float[c.data.length];
                }
                System.arraycopy(d, 0, c.stillData, 0, c.data.length);
                c.stillHave = true;
            }
            return true;
        } catch (Throwable t) {
            Apex.LOG.warn("LEGION: posing a kept entity failed, it is drawn normally", t);
            return false;
        }
    }

    private static final float[] sTmp = new float[MAXPARTS * 12],
            sA = new float[12],
            sB = new float[12],
            sC = new float[12];
    private static final float[] sHead = new float[12], sArm = new float[12], sRy = new float[12];

    static boolean poseShadow(Cached c, float[] m, Pose p, float[] d, boolean locked) {
        if (c == null || c.par == null || d.length < c.data.length) {
            return false;
        }
        try {
            System.arraycopy(c.data, 0, d, 0, c.data.length);
            int at = 0, bodyAt = -1;
            boolean headOk = false, armOk = false;
            for (int q = 0; q < c.count; q++) {
                final int mesh = c.mesh[q];
                final int parts = meshParts[mesh];
                final int len = HEAD + parts * 12;
                final int po = q * 6;
                final Object model = meshModel[mesh];
                if (c.par[po + 5] != 0.0F && c.att[q] == 0 && EntityEngine.shadowPosable(model)) {
                    int got =
                            EntityEngine.bonesPure(
                                    model,
                                    c.par[po] + p.df,
                                    p.g,
                                    p.h,
                                    p.i,
                                    p.j,
                                    c.par[po + 5],
                                    p.swing,
                                    p.rightItem,
                                    p.baby,
                                    p.sneak,
                                    p.ride,
                                    p.aim,
                                    sTmp,
                                    0);
                    if (got < 0 && locked) {
                        EntityEngine.posePt = p.pt;
                        got =
                                EntityEngine.bonesFor(
                                        model,
                                        p.entity,
                                        c.par[po] + p.df,
                                        p.g,
                                        p.h,
                                        p.i,
                                        p.j,
                                        c.par[po + 5],
                                        p.swing,
                                        p.rightItem,
                                        p.baby,
                                        p.sneak,
                                        p.aim,
                                        sTmp,
                                        0);
                    }
                    if (got != parts) {
                        for (int k = 0; k < parts; k++) {
                            final int o = at + HEAD + k * 12;
                            System.arraycopy(c.data, o, sTmp, k * 12, 12);
                        }
                    }
                    if (bodyAt < 0 && c.pass[q] != 1 && model instanceof PlayerModel) {
                        bodyAt = at;
                        headOk = under(c.data, at, 0, sTmp, sHead, sA, sB, sC);
                        armOk = under(c.data, at, 2, sTmp, sArm, sA, sB, sC);
                    }
                    final long hid = c.hid[q];
                    for (int k = 0; k < parts; k++) {
                        final int o = at + HEAD + k * 12;
                        if (k < 64 && (hid & (1L << k)) != 0) {
                            java.util.Arrays.fill(d, o, o + 12, 0.0F);
                        } else {
                            System.arraycopy(sTmp, k * 12, d, o, 12);
                        }
                    }
                    if (c.pass[q] != 1 && c.pass[q] != 4) {
                        d[at + 26] = p.overlay;
                    }
                }
                at += len;
            }
            at = 0;
            for (int q = 0; q < c.count; q++) {
                final int len = HEAD + meshParts[c.mesh[q]] * 12;
                final int a = c.att[q];
                if (a != 0 && bodyAt >= 0 && (a == 1 && headOk || a == 2 && armOk)) {
                    mul(a == 1 ? sHead : sArm, c.data, at, sA, 0);
                    System.arraycopy(sA, 0, d, at, 12);
                }
                at += len;
            }
            lastHeadOk = bodyAt >= 0 && headOk;
            lastArmOk = bodyAt >= 0 && armOk;
            lastTurn = p.bodyDelta != 0.0F;
            if (p.bodyDelta != 0.0F) {
                final double rad = Math.toRadians(p.bodyDelta);
                final float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);
                java.util.Arrays.fill(sRy, 0.0F);
                sRy[0] = cs;
                sRy[2] = -sn;
                sRy[4] = 1.0F;
                sRy[6] = sn;
                sRy[8] = cs;
                at = 0;
                for (int q = 0; q < c.count; q++) {
                    final int len = HEAD + meshParts[c.mesh[q]] * 12;
                    mul(sRy, d, at, sA, 0);
                    System.arraycopy(sA, 0, d, at, 12);
                    at += len;
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean lastHeadOk, lastArmOk, lastTurn;

    static float[] shadowHead() {
        return lastHeadOk ? sHead : null;
    }

    static float[] shadowArm() {
        return lastArmOk ? sArm : null;
    }

    static float[] shadowTurn() {
        return lastTurn ? sRy : null;
    }

    static Object meshModelOf(int mesh) {
        return meshModel[mesh];
    }

    static final int HEAD_FLOATS = HEAD;

    static int meshVbo() {
        return meshVbo;
    }

    static int ebo() {
        return ebo;
    }

    static int meshFirst(int m) {
        return meshFirst[m];
    }

    static int meshCount(int m) {
        return meshCount[m];
    }

    static int meshParts(int m) {
        return meshParts[m];
    }

    static int clsTex(int c) {
        return c >= 0 && c < classes && CLS[c] != null ? CLS[c].tex : 0;
    }

    static long layerOf(int tex) {
        final long v = layerGet(tex);
        return v < 0 ? -1L : v;
    }

    static int count(Cached c) {
        return c.count;
    }

    static int mesh(Cached c, int i) {
        return c.mesh[i];
    }

    static int tex(Cached c, int i) {
        return c.tex[i];
    }

    static int pass(Cached c, int i) {
        return c.pass[i];
    }

    static float[] data(Cached c) {
        return c.data;
    }

    static float rate(Cached c, int k) {
        return c.rate == null ? Float.NaN : c.rate[k];
    }

    static long time(Cached c) {
        return c.t;
    }

    private static boolean baseOk;
    private static Entity baseEntity;
    private static int baseMesh = -1;
    private static long baseCl = -1L;
    private static int baseTex;

    private static final class Cls {
        int w, h, minF, magF, wrap, fmt, tex, layers, cap;
        long[] copied;
        int[] free = new int[16];
        int nFree;
        int[] pend = new int[16];
        int nPend;
        boolean bad, checked;
    }

    private static final Cls[] CLS = new Cls[MAXCLS];
    private static int classes;
    private static final long NONE = -1L, ABSENT = Long.MIN_VALUE;
    private static final int[] layerKey = new int[4096];
    private static final long[] layerVal = new long[4096];
    private static int layerCount;

    private static long layerGet(int tex) {
        int h = (tex * 0x9E3779B1) >>> 20;
        while (layerKey[h] != 0) {
            if (layerKey[h] == tex) {
                return layerVal[h];
            }
            h = (h + 1) & 4095;
        }
        return ABSENT;
    }

    public static void forget(int tex) {
        if (tex <= 0) {
            return;
        }
        int h = (tex * 0x9E3779B1) >>> 20;
        while (layerKey[h] != 0) {
            if (layerKey[h] == tex) {
                final long v = layerVal[h];
                if (v >= 0L) {
                    final Cls c = CLS[(int) (v >> 24)];
                    if (c != null) {
                        if (c.nPend == c.pend.length) {
                            c.pend = java.util.Arrays.copyOf(c.pend, c.nPend * 2);
                        }
                        c.pend[c.nPend++] = (int) (v & 0xFFFFFFL);
                    }
                }
                layerVal[h] = ABSENT;
                return;
            }
            h = (h + 1) & 4095;
        }
    }

    private static void layerPut(int tex, long v) {
        if (layerCount >= 2048) {
            layersFull = true;
            return;
        }
        int h = (tex * 0x9E3779B1) >>> 20;
        while (layerKey[h] != 0 && layerKey[h] != tex) {
            h = (h + 1) & 4095;
        }
        if (layerKey[h] == 0) {
            layerCount++;
        }
        layerKey[h] = tex;
        layerVal[h] = v;
    }

    private static void layerClear() {
        java.util.Arrays.fill(layerKey, 0);
        layerCount = 0;
    }

    private static boolean layersFull;

    private static int checks, mismatches;
    private static long frames;
    private static final int PASSES = 10;
    private static final int[] PASS_ORDER = {0, 2, 7, 5, 6, 4, 9, 3, 1, 8};
    private static final int[] rej = new int[4];
    private static long lastReport = System.nanoTime();

    public static boolean usable() {
        return active && !failed;
    }

    private static int frameNo;
    private static int[] gCount = new int[PASSES * MAXCLS * 8],
            cmdStart = new int[PASSES * MAXCLS],
            cmdNum = new int[PASSES * MAXCLS];

    public static int frameNo() {
        return frameNo;
    }

    private static long doneTotal;

    public static long total() {
        return doneTotal + n;
    }

    public static void begin() {
        frameNo++;
        doneTotal += n;
        n = 0;
        recEnd = 0;
        baseOk = false;
        baseEntity = null;
        active = false;
        report();
        if (!ApexConfig.entityLegion || failed || EntityEngine.failed()) {
            return;
        }
        if (!tried) {
            tried = true;
            try {
                init();
                ok = true;
            } catch (Throwable t) {
                ok = false;
                Apex.LOG.warn("LEGION unavailable, entities use the CPU engine: {}", t.toString());
            }
        }
        if (!ok) {
            return;
        }
        if (layersFull) {
            layerClear();
            for (int c = 0; c < classes; c++) {
                CLS[c].layers = 0;
                CLS[c].nFree = 0;
                CLS[c].nPend = 0;
            }
            layersFull = false;
        }
        for (int c = 0; c < classes; c++) {
            final Cls x = CLS[c];
            while (x.nPend > 0) {
                if (x.nFree == x.free.length) {
                    x.free = java.util.Arrays.copyOf(x.free, x.nFree * 2);
                }
                x.free[x.nFree++] = x.pend[--x.nPend];
            }
        }
        active = true;
    }

    public static void end() {
        if (n > 0) {
            flush();
        }
        active = false;
    }

    private static void report() {
        final long now = System.nanoTime();
        if (now - lastReport < 10_000_000_000L) {
            return;
        }
        lastReport = now;
        if (frames == 0 && rej[0] + rej[1] + rej[2] + rej[3] == 0) {
            return;
        }
        frames = 0;
        java.util.Arrays.fill(rej, 0);
    }

    static boolean tryQueue(
            Object self, Entity e, float f, float g, float h, float i, float j, float k) {
        if (!active || failed || n >= MAXN) {
            return false;
        }
        if (StreamVbo.compileDepth > 0) {
            return false;
        }
        final boolean prevOk = baseOk;
        baseOk = false;
        try {
            Integer mesh = MESH.get(self);
            if (mesh == null) {
                mesh = addMesh(self);
                MESH.put(self, mesh);
            }
            if (mesh < 0) {
                return false;
            }
            meshModel[mesh] = self;
            boolean hurtNow = false;
            if (e instanceof LivingEntity) {
                final LivingEntity l = (LivingEntity) e;
                if (l.hurtTime != 0 && Tableau.capturing && !Tableau.shadowCapturing) {
                    Tableau.capMiss++;
                }
                hurtNow = l.hurtTime != 0 || l.deathTime != 0;
            }
            if (LegionState.tex2On && !hurtNow && LegionState.ovA <= 0.0F) {
                rej[0]++;
                return false;
            }
            final boolean basic =
                    LegionState.unit == 0 && LegionState.tex0On && LegionState.tex0 > 0;
            final int pass;
            if (basic
                    && LegionState.lighting
                    && !LegionState.blend
                    && LegionState.depthFunc == 515
                    && LegionState.depthMask) {
                pass = LegionState.cull ? 2 : 0;
            } else if (basic
                    && !LegionState.lighting
                    && LegionState.blend
                    && LegionState.blendSrc == 768
                    && LegionState.blendDst == 1
                    && LegionState.depthFunc == 514
                    && !LegionState.depthMask
                    && prevOk
                    && baseEntity == e
                    && baseMesh == mesh) {
                pass = 1;
            } else if (LegionState.unit == 0
                    && !LegionState.tex0On
                    && LegionState.blend
                    && LegionState.blendSrc == 770
                    && LegionState.blendDst == 771
                    && LegionState.depthFunc == 514
                    && prevOk
                    && baseEntity == e
                    && baseMesh == mesh
                    && baseCl >= 0) {
                pass = 3;
            } else if (basic
                    && LegionState.blend
                    && LegionState.blendSrc == 1
                    && LegionState.blendDst == 1
                    && LegionState.depthFunc == 515
                    && LegionState.depthMask
                    && prevOk
                    && baseEntity == e
                    && baseMesh == mesh) {
                pass = 4;
            } else if (e != null
                    && LegionState.unit == 0
                    && LegionState.tex0On
                    && LegionState.tex0 > 0
                    && LegionState.lighting
                    && LegionState.blend
                    && LegionState.blendSrc == 770
                    && LegionState.blendDst == 771
                    && LegionState.depthFunc == 515
                    && LegionState.depthMask
                    && prevOk
                    && baseEntity == e) {
                pass = 5;
            } else if (e != null
                    && LegionState.unit == 0
                    && LegionState.tex0On
                    && LegionState.tex0 > 0
                    && LegionState.lighting
                    && LegionState.blend
                    && LegionState.blendSrc == 770
                    && LegionState.blendDst == 771
                    && LegionState.depthFunc == 515
                    && !LegionState.depthMask) {
                pass = 6;
            } else if (basic
                    && LegionState.blend
                    && LegionState.blendSrc == 1
                    && LegionState.blendDst == 1
                    && LegionState.depthFunc == 514
                    && prevOk
                    && baseEntity == e
                    && baseMesh == mesh) {
                pass = 9;
            } else {
                rej[1]++;
                return false;
            }
            final int parts = meshParts[mesh];
            final int len = HEAD + parts * 12;
            if (recEnd + len > MAXFLOATS) {
                rej[3]++;
                return false;
            }
            final long cl = pass == 3 ? baseCl : layerFor(LegionState.tex0);
            if (cl < 0) {
                rej[2]++;
                return false;
            }
            final int base = recEnd;
            if (EntityEngine.bones(self, e, f, g, h, i, j, k, rec, base + HEAD) != parts) {
                rej[3]++;
                return false;
            }
            if (Tableau.capturing) {
                final int po = n * 6;
                recPar[po] = f;
                recPar[po + 1] = g;
                recPar[po + 2] = h;
                recPar[po + 3] = i;
                recPar[po + 4] = j;
                recPar[po + 5] = k;
                long hid = 0L;
                for (int p = 0; p < parts && p < 64; p++) {
                    final int o = base + HEAD + p * 12;
                    boolean zero = true;
                    for (int q = 0; q < 12; q++) {
                        if (rec[o + q] != 0.0F) {
                            zero = false;
                            break;
                        }
                    }
                    if (zero) {
                        hid |= 1L << p;
                    }
                }
                recHid[n] = hid;
                recAtt[n] = (byte) attach;
            }
            MatrixMirror.modelview(mvBuf);
            final float[] r = rec;
            r[base] = mvBuf.get(0);
            r[base + 1] = mvBuf.get(1);
            r[base + 2] = mvBuf.get(2);
            r[base + 3] = mvBuf.get(4);
            r[base + 4] = mvBuf.get(5);
            r[base + 5] = mvBuf.get(6);
            r[base + 6] = mvBuf.get(8);
            r[base + 7] = mvBuf.get(9);
            r[base + 8] = mvBuf.get(10);
            r[base + 9] = mvBuf.get(12);
            r[base + 10] = mvBuf.get(13);
            r[base + 11] = mvBuf.get(14);
            r[base + 12] = LegionState.lu;
            r[base + 13] = LegionState.lv;
            r[base + 14] = (int) (cl & 0xFFFFFFL);
            r[base + 15] =
                    pass == 1
                            ? 1
                            : pass == 3
                                    ? (LegionState.lighting ? 2 : 3)
                                    : pass == 4 && !LegionState.lighting ? 4 : 0;
            r[base + 16] = LegionState.r;
            r[base + 17] = LegionState.g;
            r[base + 18] = LegionState.b;
            r[base + 19] = LegionState.a;
            r[base + 23] = ovPacked();
            r[base + 26] =
                    (hurtNow || LegionState.ovA > 0.0F)
                                    && LegionState.tex2On
                                    && pass != 1
                                    && pass != 3
                                    && pass != 4
                                    && pass != 5
                            ? ovAmount()
                            : 0.0F;
            r[base + 27] = 0.0F;
            if (pass == 1) {
                mvBuf.clear();
                MatrixMirror.texture(mvBuf);
                r[base + 20] = mvBuf.get(0);
                r[base + 21] = mvBuf.get(1);
                r[base + 22] = mvBuf.get(4);
                r[base + 23] = mvBuf.get(5);
                r[base + 24] = mvBuf.get(12);
                r[base + 25] = mvBuf.get(13);
            }
            mvBuf.clear();
            recOff[n] = base;
            recMesh[n] = mesh;
            recCls[n] = (int) (cl >> 24);
            recPass[n] = pass;
            recTex[n] = pass == 3 ? baseTex : LegionState.tex0;
            recEnd += len;
            n++;
            baseOk = true;
            if (pass == 0 || pass == 2 || pass == 6) {
                baseEntity = e;
                baseMesh = mesh;
                baseCl = cl;
                baseTex = LegionState.tex0;
            }
            if (checks < 64 || (n & 511) == 0) {
                verify();
            }
            return true;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("LEGION switched off, entities use the CPU engine", t);
            return false;
        }
    }

    private static void verify() {
        checks++;
        final int tex = GL11.glGetInteger(32873);
        final boolean lit = GL11.glIsEnabled(2896),
                blend = GL11.glIsEnabled(3042),
                cull = GL11.glIsEnabled(2884);
        final String bad;
        if (tex != LegionState.tex0) {
            bad = "texture " + tex + " vs " + LegionState.tex0;
        } else if (lit != LegionState.lighting
                || blend != LegionState.blend
                || cull != LegionState.cull) {
            bad =
                    "switches lighting/blend/cull "
                            + lit
                            + "/"
                            + blend
                            + "/"
                            + cull
                            + " vs "
                            + LegionState.lighting
                            + "/"
                            + LegionState.blend
                            + "/"
                            + LegionState.cull;
        } else if (GL11.glGetInteger(2932) != LegionState.depthFunc
                || GL11.glGetBoolean(2930) != LegionState.depthMask) {
            bad = "depth func/mask";
        } else if (blend
                && (GL11.glGetInteger(3041) != LegionState.blendSrc
                        || GL11.glGetInteger(3040) != LegionState.blendDst)) {
            bad = "blend function";
        } else {
            return;
        }
        n--;
        recEnd = recOff[n];
        baseOk = false;
        if (++mismatches >= 3) {
            failed = true;
            Apex.LOG.warn(
                    "LEGION switched off: GL state mirror differs from the driver ({}); raw GL calls outside GlStateManager",
                    bad);
        }
    }

    private static long layerFor(int tex) {
        final long c = layerGet(tex);
        final long now = System.nanoTime();
        if (c != ABSENT) {
            if (c < 0) {
                return -1;
            }
            final Cls cls = CLS[(int) (c >> 24)];
            final int layer = (int) (c & 0xFFFFFFL);
            if (now - cls.copied[layer] > 2_000_000_000L && !copy(cls, tex, layer, now)) {
                return -1;
            }
            return c;
        }
        final int w = GL11.glGetTexLevelParameteri(3553, 0, 4096);
        final int h = GL11.glGetTexLevelParameteri(3553, 0, 4097);
        int minF = GL11.glGetTexParameteri(3553, 10241);
        final int magF = GL11.glGetTexParameteri(3553, 10240);
        final int wrap = GL11.glGetTexParameteri(3553, 10242);
        final int srcFmt = TexCopy.internalFormat();
        if (minF >= 9984) {
            minF = (minF == 9984 || minF == 9986) ? 9728 : 9729;
        }
        final int fmt = (srcFmt == 6408 || srcFmt == 4) ? 6408 : 32856;
        Cls cls = null;
        int ci = -1;
        if (w >= 16 && h >= 16 && w <= 512 && h <= 512) {
            for (int q = 0; q < classes; q++) {
                final Cls x = CLS[q];
                if (x.w == w
                        && x.h == h
                        && x.minF == minF
                        && x.magF == magF
                        && x.wrap == wrap
                        && x.fmt == fmt) {
                    cls = x;
                    ci = q;
                    break;
                }
            }
            if (cls == null && classes < MAXCLS) {
                cls = newClass(w, h, minF, magF, wrap, fmt);
                ci = classes - 1;
            }
        }
        if (cls == null || cls.bad) {
            layerPut(tex, NONE);
            return -1;
        }
        if (cls.nFree == 0 && cls.layers >= cls.cap) {
            layersFull = true;
            return -1;
        }
        final int layer = cls.nFree > 0 ? cls.free[--cls.nFree] : cls.layers++;
        if (!copy(cls, tex, layer, now)) {
            layerPut(tex, NONE);
            return -1;
        }
        final long packed = ((long) ci << 24) | layer;
        layerPut(tex, packed);
        return packed;
    }

    private static boolean copy(Cls cls, int tex, int layer, long now) {
        if (cls.bad) {
            return false;
        }
        if (!TexCopy.toLayer(tex, cls.tex, layer, cls.w, cls.h)) {
            cls.bad = true;
            Apex.LOG.warn(
                    "LEGION: texture copy into a {}x{} array failed (image copy and framebuffer copy), that texture size uses the normal path",
                    cls.w,
                    cls.h);
            return false;
        }
        cls.copied[layer] = now;
        cls.checked = true;
        return true;
    }

    private static Cls newClass(int w, int h, int minF, int magF, int wrap, int fmt) {
        final Cls c = new Cls();
        c.w = w;
        c.h = h;
        c.minF = minF;
        c.magF = magF;
        c.wrap = wrap;
        c.fmt = fmt;
        c.cap = (int) Math.max(8, Math.min(192, (12L << 20) / ((long) w * h * 4)));
        c.copied = new long[c.cap];
        final int prevUnit = GL11.glGetInteger(34016);
        if (prevUnit != 33984) {
            GL13.glActiveTexture(33984);
        }
        c.tex = GL11.glGenTextures();
        GL11.glBindTexture(35866, c.tex);
        if (fmt == 32856) {
            GL42.glTexStorage3D(35866, 1, 32856, w, h, c.cap);
        } else {
            GL12.glTexImage3D(35866, 0, fmt, w, h, c.cap, 0, 32993, 33639, (ByteBuffer) null);
            GL11.glTexParameteri(35866, 33084, 0);
            GL11.glTexParameteri(35866, 33085, 0);
        }
        GL11.glTexParameteri(35866, 10241, minF);
        GL11.glTexParameteri(35866, 10240, magF);
        GL11.glTexParameteri(35866, 10242, wrap);
        GL11.glTexParameteri(35866, 10243, wrap);
        GL11.glBindTexture(35866, 0);
        if (prevUnit != 33984) {
            GL13.glActiveTexture(prevUnit);
        }
        CLS[classes++] = c;
        return c;
    }

    private static int addMesh(Object model) {
        final float[][] parts = EntityEngine.legionMesh(model);
        return addParts(
                parts,
                model.getClass() == PlayerModel.class && parts != null && parts.length == 12
                        ? 7
                        : -1);
    }

    private static int[] vcol;
    private static boolean vertexColours, lineMode, flatMode, perVertexLight, cpuMode;
    private static final int DYN_SLOTS = 16, DYN_QUADS = 64, BIG_SLOTS = 4, BIG_QUADS = 256;
    private static final int LINE_FIRST = MAXQUADS * 6;
    private static final int[] dynMesh = new int[DYN_SLOTS];
    private static final boolean[] meshLine = new boolean[MAXMESH];
    private static final int[] bigMesh = new int[BIG_SLOTS];
    private static int dynUsed, bigUsed;
    private static boolean cpuOverlay;

    private static float ovAmount() {
        return LegionState.ovA > 0.0F ? LegionState.ovA : 0.3F;
    }

    private static float ovPacked() {
        return LegionState.ovA > 0.0F
                ? (float)
                        (Math.round(LegionState.ovR * 255.0F) << 16
                                | Math.round(LegionState.ovG * 255.0F) << 8
                                | Math.round(LegionState.ovB * 255.0F))
                : 0.0F;
    }

    private static boolean dynReady, dynBad;
    private static ByteBuffer stage;
    private static long stageLo;
    private static int dirtyLo = Integer.MAX_VALUE, dirtyHi;

    private static ByteBuffer stageAt(int slot, int bytes) {
        if (stage == null) {
            stageLo = (long) meshFirst[dynMesh[0]] * VERT;
            final long hi = (long) (meshFirst[bigMesh[BIG_SLOTS - 1]] + BIG_QUADS * 4) * VERT;
            stage = ByteBuffer.allocateDirect((int) (hi - stageLo)).order(ByteOrder.nativeOrder());
        }
        final int off = (int) ((long) meshFirst[slot] * VERT - stageLo);
        dirtyLo = Math.min(dirtyLo, off);
        dirtyHi = Math.max(dirtyHi, off + bytes);
        stage.clear();
        stage.position(off);
        return stage;
    }

    private static void uploadStage() {
        if (dirtyHi <= dirtyLo) {
            return;
        }
        final int prev = Bindings.arrayBuffer();
        stage.limit(dirtyHi).position(dirtyLo);
        GL15.glBindBuffer(34962, meshVbo);
        GL15.glBufferSubData(34962, stageLo + dirtyLo, stage);
        GL15.glBindBuffer(34962, prev);
        dirtyLo = Integer.MAX_VALUE;
        dirtyHi = 0;
    }

    private static boolean dynSlots() {
        if (dynBad) {
            return false;
        }
        if (!dynReady) {
            for (int i = 0; i < DYN_SLOTS; i++) {
                final int[] g = colouredMesh(new float[DYN_QUADS * 32], new int[DYN_QUADS * 4]);
                if (g.length == 0) {
                    dynBad = true;
                    return false;
                }
                dynMesh[i] = g[1];
            }
            for (int i = 0; i < BIG_SLOTS; i++) {
                final int[] g = colouredMesh(new float[BIG_QUADS * 32], new int[BIG_QUADS * 4]);
                if (g.length == 0) {
                    dynBad = true;
                    return false;
                }
                bigMesh[i] = g[1];
            }
            dynReady = true;
        }
        return true;
    }

    private static int takeSlot(int quads) {
        if (quads <= DYN_QUADS && dynUsed < DYN_SLOTS) {
            return dynMesh[dynUsed];
        }
        if (quads <= BIG_QUADS && bigUsed < BIG_SLOTS) {
            return bigMesh[bigUsed];
        }
        return -1;
    }

    private static void commitSlot(int slot) {
        if (dynUsed < DYN_SLOTS && slot == dynMesh[dynUsed]) {
            dynUsed++;
        } else {
            bigUsed++;
        }
    }

    private static void dynWrite(
            int slot,
            java.nio.ByteBuffer src,
            int stride,
            int colourAt,
            int[] order,
            int uvAt,
            int lmAt) {
        final int verts = order.length;
        final ByteBuffer bb = stageAt(slot, verts * VERT);
        final int up = snorm(0.0F) | (snorm(1.0F) << 10);
        for (int v = 0; v < verts; v++) {
            final int o = order[v] * stride;
            bb.putFloat(src.getFloat(o))
                    .putFloat(src.getFloat(o + 4))
                    .putFloat(src.getFloat(o + 8));
            if (uvAt < 0) {
                bb.putFloat(0.0F).putFloat(0.0F);
            } else {
                bb.putFloat(src.getFloat(o + uvAt)).putFloat(src.getFloat(o + uvAt + 4));
            }
            bb.putInt(up);
            bb.put((byte) 0);
            if (lmAt < 0) {
                bb.put((byte) 0).put((byte) 0);
            } else {
                bb.put((byte) Math.min(255, src.getShort(o + lmAt) & 0xFFFF))
                        .put((byte) Math.min(255, src.getShort(o + lmAt + 2) & 0xFFFF));
            }
            bb.put((byte) 0);
            bb.putInt(src.getInt(o + colourAt));
        }
    }

    private static int[] seq(int n) {
        final int[] o = new int[n];
        for (int i = 0; i < n; i++) {
            o[i] = i;
        }
        return o;
    }

    private static boolean dynGo(
            com.mojang.blaze3d.vertex.BufferBuilder b,
            int[] order,
            int uvAt,
            int lmAt,
            int colourAt,
            int stride,
            int count,
            boolean line,
            boolean flat,
            boolean lights) {
        if (!dynSlots()) {
            return false;
        }
        final int slot = takeSlot((order.length + 3) / 4);
        if (slot < 0) {
            return false;
        }
        try {
            dynWrite(slot, b.getBuffer(), stride, colourAt, order, uvAt, lmAt);
        } catch (Throwable t) {
            dynBad = true;
            return false;
        }
        meshCount[slot] = count;
        meshLine[slot] = line;
        lineMode = line;
        flatMode = flat;
        perVertexLight = lights;
        try {
            if (colouredQueue(new int[] {-1, slot})) {
                commitSlot(slot);
                return true;
            }
        } finally {
            lineMode = false;
            flatMode = false;
            perVertexLight = false;
        }
        meshLine[slot] = false;
        return false;
    }

    public static boolean cpuPosed(float[] w, int vertices) {
        return cpuPosed(w, vertices, false);
    }

    public static boolean cpuPosed(float[] w, int vertices, boolean hurt) {
        if (!active
                || failed
                || vertices == 0
                || StillCache.isOpen()
                || vertices % 4 != 0
                || vertices / 4 > BIG_QUADS
                || !dynSlots()
                || LegionState.tex2On && !hurt && LegionState.ovA <= 0.0F) {
            return false;
        }
        final int slot = takeSlot(vertices / 4);
        if (slot < 0) {
            return false;
        }
        try {
            final ByteBuffer bb = stageAt(slot, vertices * VERT);
            for (int v = 0; v < vertices; v++) {
                final int o = v * 8;
                bb.putFloat(w[o])
                        .putFloat(w[o + 1])
                        .putFloat(w[o + 2])
                        .putFloat(w[o + 3])
                        .putFloat(w[o + 4]);
                bb.putInt(snorm(w[o + 5]) | (snorm(w[o + 6]) << 10) | (snorm(w[o + 7]) << 20));
                bb.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
                bb.putInt(0);
            }
        } catch (Throwable t) {
            dynBad = true;
            return false;
        }
        meshCount[slot] = vertices / 4 * 6;
        meshLine[slot] = false;
        final int col =
                (Math.round(LegionState.a * 255.0F) << 24)
                        | (Math.round(LegionState.r * 255.0F) << 16)
                        | (Math.round(LegionState.g * 255.0F) << 8)
                        | Math.round(LegionState.b * 255.0F);
        cpuMode = true;
        cpuOverlay = LegionState.tex2On;
        forced = new int[] {-1, slot};
        try {
            if (itemQueue0(null, col, null)) {
                commitSlot(slot);
                return true;
            }
        } finally {
            cpuMode = false;
            cpuOverlay = false;
            forced = null;
        }
        return false;
    }

    public static boolean dynamicQuads(com.mojang.blaze3d.vertex.BufferBuilder b) {
        if (!active
                || failed
                || b.getDrawMode() != 7
                || b.getFormat()
                        != com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR) {
            return false;
        }
        final int vc = b.getVertexCount();
        if (vc == 0 || vc % 4 != 0 || vc / 4 > BIG_QUADS) {
            return false;
        }
        return dynGo(b, seq(vc), 12, -1, 20, 24, vc / 4 * 6, false, false, false);
    }

    public static boolean dynamicLines(com.mojang.blaze3d.vertex.BufferBuilder b) {
        if (!active
                || failed
                || classes == 0
                || b.getDrawMode() != 3
                || b.getFormat() != com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR) {
            return false;
        }
        final int vc = b.getVertexCount();
        if (vc < 2 || vc > 64) {
            return false;
        }
        return dynGo(b, seq(vc), -1, -1, 12, 16, (vc - 1) * 2, true, true, false);
    }

    public static boolean dynamicStrip(com.mojang.blaze3d.vertex.BufferBuilder b) {
        if (!active
                || failed
                || classes == 0
                || b.getDrawMode() != 5
                || b.getFormat() != com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR) {
            return false;
        }
        final int vc = b.getVertexCount();
        if (vc < 3 || vc - 2 > BIG_QUADS) {
            return false;
        }
        final int[] order = new int[(vc - 2) * 4];
        for (int t = 0; t < vc - 2; t++) {
            order[t * 4] = t;
            order[t * 4 + 1] = t + 1;
            order[t * 4 + 2] = t + 2;
            order[t * 4 + 3] = t + 2;
        }
        return dynGo(b, order, -1, -1, 12, 16, (vc - 2) * 6, false, true, false);
    }

    public static boolean dynamicMining(com.mojang.blaze3d.vertex.BufferBuilder b) {
        if (!active
                || failed
                || b.getDrawMode() != 7
                || b.getFormat() != com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK) {
            return false;
        }
        final int vc = b.getVertexCount();
        if (vc == 0 || vc % 4 != 0 || vc / 4 > BIG_QUADS) {
            return false;
        }
        return dynGo(b, seq(vc), 16, 24, 12, 28, vc / 4 * 6, false, false, true);
    }

    public static int[] colouredMesh(float[] p, int[] rgba) {
        vcol = rgba;
        try {
            final int m = addParts(new float[][] {p}, -1);
            return m < 0 ? NO_ITEM : new int[] {-1, m};
        } finally {
            vcol = null;
        }
    }

    public static boolean colouredQueue(int[] g) {
        if (g == null || g.length == 0) {
            return false;
        }
        forced = g;
        vertexColours = true;
        try {
            return itemQueue0(null, -1, null);
        } finally {
            forced = null;
            vertexColours = false;
        }
    }

    private static int addParts(float[][] parts, int lod) {
        if (parts == null || parts.length > MAXPARTS || meshes >= MAXMESH) {
            return -1;
        }
        int quads = 0;
        for (float[] p : parts) {
            quads += p.length / 32;
        }
        if (quads > MAXQUADS || (long) (meshVerts + quads * 4) * VERT > MESH_CAP) {
            return -1;
        }
        final ByteBuffer bb = scratch(quads * 4 * VERT);
        for (int b = 0; b < parts.length; b++) {
            final float[] p = parts[b];
            for (int q = 0; q + 32 <= p.length; q += 32) {
                for (int v = 0; v < 4; v++) {
                    final int o = q + v * 8;
                    bb.putFloat(p[o]).putFloat(p[o + 1]).putFloat(p[o + 2]);
                    bb.putFloat(p[o + 3]).putFloat(p[o + 4]);
                    bb.putInt(snorm(p[o + 5]) | (snorm(p[o + 6]) << 10) | (snorm(p[o + 7]) << 20));
                    bb.put((byte) b).put((byte) 0).put((byte) 0).put((byte) 0);
                    bb.putInt(vcol == null ? 0 : vcol[q / 8 + v]);
                }
            }
        }
        bb.flip();
        final int prevBuf = Bindings.arrayBuffer();
        try {
            GL15.glBindBuffer(34962, meshVbo);
            GL15.glBufferSubData(34962, (long) meshVerts * VERT, bb);
        } finally {
            GL15.glBindBuffer(34962, prevBuf);
        }
        meshFirst[meshes] = meshVerts;
        meshCount[meshes] = quads * 6;
        meshParts[meshes] = parts.length;
        meshLod[meshes] = lod;
        meshVerts += quads * 4;
        return meshes++;
    }

    private static int snorm(float v) {
        return Math.round(Math.max(-1.0F, Math.min(1.0F, v)) * 511.0F) & 0x3FF;
    }

    private static boolean alphaRefAsk;
    private static int alphaRefFlushes;

    private static long frameDigest;

    public static long takeDigest() {
        final long h = frameDigest;
        frameDigest = 0L;
        return h;
    }

    public static boolean warmPasses;
    private static int warmFlushes;

    private static boolean widen() {
        warmFlushes++;
        final boolean[] has = new boolean[PASSES];
        for (int q = 0; q < n; q++) {
            has[recPass[q]] = true;
        }
        final int len = HEAD + meshParts[recMesh[0]] * 12;
        for (int p = 0; p < PASSES; p++) {
            if (!has[p] && n < MAXN && recEnd + len <= MAXFLOATS) {
                System.arraycopy(rec, recOff[0], rec, recEnd, len);
                recOff[n] = recEnd;
                recMesh[n] = recMesh[0];
                recCls[n] = recCls[0];
                recPass[n] = p;
                recTex[n] = recTex[0];
                recEnd += len;
                n++;
            }
        }
        return true;
    }

    public static void flush() {
        if (n == 0) {
            return;
        }
        final boolean widened = warmPasses && warmFlushes < 3 && widen();
        uploadStage();
        final int count = n;
        doneTotal += n;
        long h = frameDigest * 31L + count;
        for (int i = 0; i < recEnd; i++) {
            h = h * 31L + Float.floatToRawIntBits(rec[i]);
        }
        frameDigest = h;
        n = 0;
        final int prevProg = Bindings.program(),
                prevVao = Bindings.vao(),
                prevBuf = Bindings.arrayBuffer();
        final int prevSsbo = Bindings.ssbo(), prevInd = Bindings.indirect();
        final int prevUnit = Bindings.activeTexture(33984 + LegionState.unit);
        final boolean cullWas = LegionState.cull;
        boolean glintState = false, glintBlend = false;
        boolean blendWas = false, maskWas = true;
        int funcWas = 515, srcWas = 770, dstWas = 771, srcAWas = 770, dstAWas = 771;
        int commands = 0, glints = 0;
        try {
            final boolean fog = dev.apex.terrain.Fog.fogEnabled();
            final int fogMode = dev.apex.terrain.Fog.fogMode();
            final boolean alpha = LegionState.alpha;
            float alphaRef = LegionState.alphaRef;
            if (alphaRef < 0.0F || alphaRefAsk || (++alphaRefFlushes & 255) == 0) {
                final float real = GL11.glGetFloat(3010);
                alphaRefAsk = alphaRef >= 0.0F && Math.abs(real - alphaRef) > 1.0e-4F;
                LegionState.alphaRef = real;
                alphaRef = real;
            }

            final int cl = classes, ms = meshes;
            final int groups = PASSES * cl * ms;
            if (gCount.length < groups) {
                gCount = new int[groups * 2];
            } else {
                java.util.Arrays.fill(gCount, 0, groups, 0);
            }
            for (int q = 0; q < count; q++) {
                gCount[(recPass[q] * cl + recCls[q]) * ms + recMesh[q]]++;
                if (recPass[q] == 1) {
                    glints++;
                }
            }

            region = (region + 1) % RING;
            if (ffMark[region] != 0L) {
                dev.apex.gl.FrameFence.await(ffMark[region], 1_000_000_000L);
                ffMark[region] = 0L;
            }
            if (fence[region] != 0L) {
                if (dev.apex.gl.Sync.await(fence[region], false, 0L) == 0x911B) {
                    dev.apex.gl.Sync.await(fence[region], true, 1_000_000_000L);
                }
                dev.apex.gl.Sync.delete(fence[region]);
                fence[region] = 0L;
            }
            final FloatBuffer fr = fRec[region];
            final IntBuffer ii = iInt[region], ic = iCmd[region];
            fr.clear();
            ii.clear();
            ic.clear();
            if (cmdStart.length < PASSES * cl) {
                cmdStart = new int[PASSES * cl];
                cmdNum = new int[PASSES * cl];
            }
            int instance = 0;
            for (int pc = 0; pc < PASSES * cl; pc++) {
                cmdStart[pc] = commands;
                for (int m = 0; m < ms; m++) {
                    final int c = gCount[pc * ms + m];
                    if (c == 0 || commands >= MAXCMD) {
                        continue;
                    }
                    final int len = HEAD + meshParts[m] * 12;
                    final int pass = pc / cl, cls = pc % cl;
                    final int first = instance;
                    for (int q = 0; q < count; q++) {
                        if (recMesh[q] == m && recCls[q] == cls && recPass[q] == pass) {
                            ii.put(fr.position());
                            fr.put(rec, recOff[q], len);
                            instance++;
                        }
                    }
                    ic.put(meshCount[m])
                            .put(c)
                            .put(meshLine[m] ? LINE_FIRST : 0)
                            .put(meshFirst[m])
                            .put(first);
                    commands++;
                }
                cmdNum[pc] = commands - cmdStart[pc];
            }

            final long base = (long) region * REGION;
            if (!persistent) {
                final ByteBuffer a = rbRec[region], b = rbInt[region], d = rbCmd[region];
                a.limit(fr.position() * 4).position(0);
                b.limit(ii.position() * 4).position(0);
                d.limit(ic.position() * 4).position(0);
                GL15.glBindBuffer(34962, ring);
                GL15.glBufferSubData(34962, base, a);
                GL15.glBufferSubData(34962, base + REC_BYTES, b);
                GL15.glBufferSubData(34962, base + REC_BYTES + INT_BYTES, d);
                a.clear();
                b.clear();
                d.clear();
            }

            GL20.glUseProgram(prog);
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(34962, ring);
            GL30.glVertexAttribIPointer(4, 1, 5124, 0, base + REC_BYTES);
            GL30.glBindBufferRange(37074, 0, ring, base, REC_BYTES);
            GL15.glBindBuffer(36671, ring);
            GL20.glUniform1i(uFog, fog ? 1 : 0);
            GL20.glUniform1i(uFogMode, fogMode);
            GL20.glUniform1i(uAlpha, alpha ? 1 : 0);
            GL20.glUniform1f(uAlphaRef, alphaRef);
            if (prevUnit != 33984) {
                GL13.glActiveTexture(33984);
            }
            if (cullWas) {
                GL11.glDisable(2884);
            }
            if (widened) {
                GL11.glEnable(3089);
                GL11.glScissor(0, 0, 0, 0);
            }
            final long cmdBase = base + REC_BYTES + INT_BYTES;
            blendWas = LegionState.blend;
            funcWas = LegionState.depthFunc;
            maskWas = LegionState.depthMask;
            glintState = true;
            boolean culled = false, polyOffset = false;
            for (int pi = 0; pi < PASS_ORDER.length; pi++) {
                final int pass = PASS_ORDER[pi];
                boolean any = false;
                for (int c = 0; c < cl; c++) {
                    if (cmdNum[pass * cl + c] > 0) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    continue;
                }
                if (pass == 0 || pass == 2 || pass == 7) {
                    GL11.glDisable(3042);
                    GL11.glDepthFunc(515);
                    GL11.glDepthMask(true);
                    if (pass == 2 && !culled) {
                        GL11.glEnable(2884);
                        culled = true;
                    }
                } else {
                    if (culled) {
                        GL11.glDisable(2884);
                        culled = false;
                    }
                    if (!glintBlend) {
                        srcWas = LegionState.blendSrc;
                        dstWas = LegionState.blendDst;
                        srcAWas = LegionState.blendSrcA;
                        dstAWas = LegionState.blendDstA;
                        glintBlend = true;
                    }
                    GL11.glEnable(3042);
                    if (pass == 8) {
                        GL14.glBlendFuncSeparate(774, 768, 1, 0);
                        GL11.glDepthFunc(515);
                        GL11.glDepthMask(false);
                        GL11.glPolygonOffset(-3.0F, -3.0F);
                        GL11.glEnable(32823);
                        polyOffset = true;
                    } else if (pass == 6) {
                        GL11.glBlendFunc(770, 771);
                        GL11.glDepthFunc(515);
                        GL11.glDepthMask(false);
                    } else if (pass == 5) {
                        GL11.glBlendFunc(770, 771);
                        GL11.glDepthFunc(515);
                        GL11.glDepthMask(true);
                    } else if (pass == 9) {
                        GL11.glBlendFunc(1, 1);
                        GL11.glDepthFunc(514);
                        GL11.glDepthMask(true);
                    } else if (pass == 4) {
                        GL11.glBlendFunc(1, 1);
                        GL11.glDepthFunc(515);
                        GL11.glDepthMask(true);
                    } else if (pass == 3) {
                        GL11.glBlendFunc(770, 771);
                        GL11.glDepthFunc(514);
                        GL11.glDepthMask(false);
                    } else {
                        GL11.glBlendFunc(768, 1);
                        GL11.glDepthFunc(514);
                        GL11.glDepthMask(false);
                    }
                }
                for (int c = 0; c < cl; c++) {
                    final int num = cmdNum[pass * cl + c];
                    if (num > 0) {
                        GL11.glBindTexture(35866, CLS[c].tex);
                        GL43.glMultiDrawElementsIndirect(
                                pass == 7 ? 1 : 4,
                                5123,
                                cmdBase + (long) cmdStart[pass * cl + c] * 20L,
                                num,
                                0);
                    }
                }
            }
            if (polyOffset) {
                GL11.glDisable(32823);
                GL11.glPolygonOffset(0.0F, 0.0F);
            }
            if (culled) {
                GL11.glDisable(2884);
            }
            GL11.glBindTexture(35866, 0);
            if (persistent) {
                if (dev.apex.gl.FrameFence.on()) {
                    ffMark[region] = dev.apex.gl.FrameFence.mark();
                } else {
                    fence[region] = dev.apex.gl.Sync.fence();
                }
            }
            frames++;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("LEGION switched off, entities use the CPU engine", t);
        } finally {
            try {
                if (widened) {
                    GL11.glDisable(3089);
                }
                if (glintState) {
                    GL11.glDepthMask(maskWas);
                    GL11.glDepthFunc(funcWas);
                    if (glintBlend) {
                        GL14.glBlendFuncSeparate(srcWas, dstWas, srcAWas, dstAWas);
                    }
                    if (blendWas) {
                        GL11.glEnable(3042);
                    } else {
                        GL11.glDisable(3042);
                    }
                }
                if (cullWas) {
                    GL11.glEnable(2884);
                }
                if (prevUnit != 33984) {
                    GL13.glActiveTexture(prevUnit);
                }
                GL20.glUseProgram(prevProg);
                GL30.glBindVertexArray(prevVao);
                GL15.glBindBuffer(34962, prevBuf);
                GL15.glBindBuffer(36671, prevInd);
                GL15.glBindBuffer(37074, prevSsbo);
            } catch (Throwable t) {
                failed = true;
            }
        }
        recEnd = 0;
        dynUsed = 0;
        bigUsed = 0;
        EntityEngine.partsOn = 0;
    }

    private static final String VS =
            "#version 430 compatibility\n"
                    + "layout(std430, binding = 0) readonly buffer Inst { float d[]; };\n"
                    + "layout(location = 0) in vec3 aPos;\n"
                    + "layout(location = 1) in vec2 aUv;\n"
                    + "layout(location = 2) in vec4 aN4;\n"
                    + "layout(location = 3) in vec4 aBL;\n"
                    + "layout(location = 4) in int aRec;\n"
                    + "layout(location = 5) in vec4 aCol;\n"
                    + "invariant gl_Position;\n"
                    + "out vec3 vUv; out vec4 vCol; out vec2 vLm; out float vDist; out float vOv; out float vFlat; out vec3 vOvC;\n"
                    + "void main() {\n"
                    + "  int b = aRec;\n"
                    + "  vec3 aN = aN4.xyz;\n"
                    + "  mat4 mv = mat4(d[b], d[b+1], d[b+2], 0.0, d[b+3], d[b+4], d[b+5], 0.0,\n"
                    + "                 d[b+6], d[b+7], d[b+8], 0.0, d[b+9], d[b+10], d[b+11], 1.0);\n"
                    + "  int o = b + "
                    + HEAD
                    + " + int(aBL.x) * 12;\n"
                    + "  vec4 r0 = vec4(d[o], d[o+1], d[o+2], d[o+3]);\n"
                    + "  vec4 r1 = vec4(d[o+4], d[o+5], d[o+6], d[o+7]);\n"
                    + "  vec4 r2 = vec4(d[o+8], d[o+9], d[o+10], d[o+11]);\n"
                    + "  vec4 v4 = vec4(aPos, 1.0);\n"
                    + "  vec3 p = vec3(dot(r0, v4), dot(r1, v4), dot(r2, v4));\n"
                    + "  vec3 n = vec3(dot(r0.xyz, aN), dot(r1.xyz, aN), dot(r2.xyz, aN));\n"
                    + "  vec4 e = mv * vec4(p, 1.0);\n"
                    + "  gl_Position = gl_ProjectionMatrix * e;\n"
                    + "  vec4 col = vec4(d[b+16], d[b+17], d[b+18], d[b+19]);\n"
                    + "  vec2 uv = aUv;\n"
                    + "  if (d[b+15] > 2.5) {\n"
                    + "    vCol = col;\n"
                    + "  } else if (d[b+15] > 0.5 && d[b+15] < 1.5) {\n"
                    + "    vCol = col;\n"
                    + "    uv = vec2(d[b+20] * aUv.x + d[b+22] * aUv.y + d[b+24], d[b+21] * aUv.x + d[b+23] * aUv.y + d[b+25]);\n"
                    + "  } else {\n"
                    + "    vec3 ne = mat3(mv) * n;\n"
                    + "    float nl = length(ne);\n"
                    + "    ne = nl > 0.0 ? ne / nl : vec3(0.0, 1.0, 0.0);\n"
                    + "    vec3 lit = gl_LightModel.ambient.rgb\n"
                    + "      + gl_LightSource[0].diffuse.rgb * max(dot(ne, normalize(gl_LightSource[0].position.xyz)), 0.0)\n"
                    + "      + gl_LightSource[1].diffuse.rgb * max(dot(ne, normalize(gl_LightSource[1].position.xyz)), 0.0);\n"
                    + "    vCol = vec4(min(lit, vec3(1.0)) * col.rgb, col.a);\n"
                    + "  }\n"
                    + "  if (d[b+27] > 0.5) { vCol = aCol; }\n"
                    + "  vUv = vec3(uv, d[b+14]);\n"
                    + "  vLm = d[b+27] > 1.5 ? aBL.yz : vec2(d[b+12], d[b+13]);\n"
                    + "  vDist = abs(e.z);\n"
                    + "  vOv = d[b+15] > 0.5 ? 0.0 : d[b+26];\n"
                    + "  float pk = d[b+23]; vOvC = pk > 0.5 ? vec3(floor(pk / 65536.0), mod(floor(pk / 256.0), 256.0), mod(pk, 256.0)) / 255.0 : vec3(1.0, 0.0, 0.0);\n"
                    + "  vFlat = d[b+15] > 1.5 && d[b+15] < 3.5 ? 1.0 : 0.0;\n"
                    + "}\n";

    private static final String FS =
            "#version 430 compatibility\n"
                    + "uniform sampler2DArray uTex; uniform sampler2D uLight;\n"
                    + "uniform int uFog; uniform int uFogMode; uniform int uAlpha; uniform float uAlphaRef;\n"
                    + "in vec3 vUv; in vec4 vCol; in vec2 vLm; in float vDist; in float vOv; in float vFlat; in vec3 vOvC;\n"
                    + "void main() {\n"
                    + "  vec4 c = (vFlat > 0.5 ? vec4(1.0) : texture(uTex, vUv)) * vCol;\n"
                    + "  c.rgb = mix(c.rgb, vOvC, vOv);\n"
                    + "  vec4 lm = texture(uLight, (gl_TextureMatrix[1] * vec4(vLm, 0.0, 1.0)).xy);\n"
                    + "  c.rgb *= lm.rgb;\n"
                    + "  if (uAlpha == 1 && c.a <= uAlphaRef) discard;\n"
                    + "  if (uFog == 1) {\n"
                    + "    float f;\n"
                    + "    if (uFogMode == 9729) f = (gl_Fog.end - vDist) * gl_Fog.scale;\n"
                    + "    else if (uFogMode == 2049) { float x = gl_Fog.density * vDist; f = exp(-x * x); }\n"
                    + "    else f = exp(-gl_Fog.density * vDist);\n"
                    + "    c.rgb = mix(gl_Fog.color.rgb, c.rgb, clamp(f, 0.0, 1.0));\n"
                    + "  }\n"
                    + "  gl_FragColor = c;\n"
                    + "}\n";

    private static int shader(int type, String src) {
        final int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, 35713) == 0) {
            throw new IllegalStateException(
                    "legion shader: " + org.lwjgl.opengl.GL20.glGetShaderInfoLog(s, 4096));
        }
        return s;
    }

    private static void init() {
        FrameLean.clearStale();
        final ContextCapabilities caps = GLContext.getCapabilities();
        if (!caps.OpenGL43) {
            throw new IllegalStateException("OpenGL 4.3 not available");
        }
        final int v = shader(35633, VS), f = shader(35632, FS);
        prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, v);
        GL20.glAttachShader(prog, f);
        GL20.glLinkProgram(prog);
        if (GL20.glGetProgrami(prog, 35714) == 0) {
            throw new IllegalStateException(
                    "legion program: " + GL20.glGetProgramInfoLog(prog, 2048));
        }
        GL20.glDeleteShader(v);
        GL20.glDeleteShader(f);
        uFog = GL20.glGetUniformLocation(prog, "uFog");
        uFogMode = GL20.glGetUniformLocation(prog, "uFogMode");
        uAlpha = GL20.glGetUniformLocation(prog, "uAlpha");
        uAlphaRef = GL20.glGetUniformLocation(prog, "uAlphaRef");
        uTex = GL20.glGetUniformLocation(prog, "uTex");
        uLight = GL20.glGetUniformLocation(prog, "uLight");

        final int prevVao = GL11.glGetInteger(34229),
                prevBuf = GL11.glGetInteger(34964),
                prevProg = GL11.glGetInteger(35725);
        try {
            vao = GL30.glGenVertexArrays();
            meshVbo = GL15.glGenBuffers();
            ring = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(34962, meshVbo);
            GL15.glBufferData(34962, MESH_CAP, 35044);
            for (int[] a : MESH_ATTRIBS) {
                GL20.glVertexAttribPointer(a[0], a[1], a[2], a[3] != 0, VERT, a[4]);
            }
            ebo = GL15.glGenBuffers();
            GL15.glBindBuffer(34963, ebo);
            final java.nio.ShortBuffer ix = BufferUtils.createShortBuffer(MAXQUADS * 6 + 128);
            for (int q = 0; q < MAXQUADS; q++) {
                final int b0 = q * 4;
                ix.put((short) b0)
                        .put((short) (b0 + 1))
                        .put((short) (b0 + 2))
                        .put((short) b0)
                        .put((short) (b0 + 2))
                        .put((short) (b0 + 3));
            }
            for (int i = 0; i < 64; i++) {
                ix.put((short) i).put((short) (i + 1));
            }
            ix.flip();
            GL15.glBufferData(34963, ix, 35044);
            for (int[] a : MESH_ATTRIBS) {
                GL20.glEnableVertexAttribArray(a[0]);
            }
            GL20.glEnableVertexAttribArray(4);
            GL33.glVertexAttribDivisor(4, 1);

            final long total = (long) REGION * RING;
            GL15.glBindBuffer(34962, ring);
            persistent = caps.OpenGL44 || caps.GL_ARB_buffer_storage;
            if (persistent) {
                final int flags = 2 | 64 | 128;
                if (caps.OpenGL44) {
                    GL44.glBufferStorage(34962, total, flags);
                } else {
                    ARBBufferStorage.glBufferStorage(34962, total, flags);
                }
                mapped = GL30.glMapBufferRange(34962, 0L, total, flags, null);
                if (mapped == null) {
                    throw new IllegalStateException("persistent mapping failed");
                }
            } else {
                GL15.glBufferData(34962, total, 35040);
                mapped = ByteBuffer.allocateDirect((int) total);
            }
            mapped.order(ByteOrder.nativeOrder());
            for (int r = 0; r < RING; r++) {
                rbRec[r] = slice(r * REGION, REC_BYTES);
                rbInt[r] = slice(r * REGION + REC_BYTES, INT_BYTES);
                rbCmd[r] = slice(r * REGION + REC_BYTES + INT_BYTES, CMD_BYTES);
                fRec[r] = rbRec[r].asFloatBuffer();
                iInt[r] = rbInt[r].asIntBuffer();
                iCmd[r] = rbCmd[r].asIntBuffer();
            }
            GL20.glUseProgram(prog);
            GL20.glUniform1i(uTex, 0);
            GL20.glUniform1i(uLight, 1);
        } finally {
            GL20.glUseProgram(prevProg);
            GL30.glBindVertexArray(prevVao);
            GL15.glBindBuffer(34962, prevBuf);
        }
        if (GL11.glGetError() != 0) {
            throw new IllegalStateException("GL error while setting up LEGION");
        }
    }

    private static ByteBuffer slice(int off, int len) {
        final ByteBuffer d = mapped.duplicate();
        d.clear();
        d.position(off).limit(off + len);
        return d.slice().order(ByteOrder.nativeOrder());
    }
}
