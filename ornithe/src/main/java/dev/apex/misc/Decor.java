package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.block.ModelTransformation;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.ModelIdentifier;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.decoration.PaintingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SkullItem;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.map.MapDecoration;
import net.minecraft.world.map.SavedMapData;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

public final class Decor {
    private Decor() {}

    public static boolean swallow, grab;
    public static Identifier grabbed;

    private static final int STRIDE = 28;
    private static final int G_MODEL = 0, G_ITEM = 1, G_PAINT = 2, G_MAP = 3;
    private static final Identifier PAINTINGS =
            new Identifier("textures/painting/paintings_kristoffer_zetterstrand.png");

    private static boolean open, failed;
    private static int frameNo, touched;
    private static Object anchor;
    private static int ids;
    private static final Map<Long, Arena> ARENAS = new HashMap<>();
    private static final ArrayList<Arena> ACTIVE = new ArrayList<>();

    private static final class M {
        double a00 = 1, a01, a02, t0, a10, a11 = 1, a12, t1, a20, a21, a22 = 1, t2;
        double c00, c01, c02, c10, c11, c12, c20, c21, c22, sgn;

        M copy() {
            final M m = new M();
            m.a00 = a00;
            m.a01 = a01;
            m.a02 = a02;
            m.t0 = t0;
            m.a10 = a10;
            m.a11 = a11;
            m.a12 = a12;
            m.t1 = t1;
            m.a20 = a20;
            m.a21 = a21;
            m.a22 = a22;
            m.t2 = t2;
            return m;
        }

        void translate(double x, double y, double z) {
            t0 += a00 * x + a01 * y + a02 * z;
            t1 += a10 * x + a11 * y + a12 * z;
            t2 += a20 * x + a21 * y + a22 * z;
        }

        void scale(double x, double y, double z) {
            a00 *= x;
            a10 *= x;
            a20 *= x;
            a01 *= y;
            a11 *= y;
            a21 *= y;
            a02 *= z;
            a12 *= z;
            a22 *= z;
        }

        void rotate(double deg, double x, double y, double z) {
            final double len = Math.sqrt(x * x + y * y + z * z);
            x /= len;
            y /= len;
            z /= len;
            final double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r), k = 1.0 - c;
            final double r00 = k * x * x + c, r01 = k * x * y - s * z, r02 = k * x * z + s * y;
            final double r10 = k * x * y + s * z, r11 = k * y * y + c, r12 = k * y * z - s * x;
            final double r20 = k * x * z - s * y, r21 = k * y * z + s * x, r22 = k * z * z + c;
            final double n00 = a00 * r00 + a01 * r10 + a02 * r20,
                    n01 = a00 * r01 + a01 * r11 + a02 * r21,
                    n02 = a00 * r02 + a01 * r12 + a02 * r22;
            final double n10 = a10 * r00 + a11 * r10 + a12 * r20,
                    n11 = a10 * r01 + a11 * r11 + a12 * r21,
                    n12 = a10 * r02 + a11 * r12 + a12 * r22;
            final double n20 = a20 * r00 + a21 * r10 + a22 * r20,
                    n21 = a20 * r01 + a21 * r11 + a22 * r21,
                    n22 = a20 * r02 + a21 * r12 + a22 * r22;
            a00 = n00;
            a01 = n01;
            a02 = n02;
            a10 = n10;
            a11 = n11;
            a12 = n12;
            a20 = n20;
            a21 = n21;
            a22 = n22;
        }

        void mul(M o) {
            final double n00 = a00 * o.a00 + a01 * o.a10 + a02 * o.a20,
                    n01 = a00 * o.a01 + a01 * o.a11 + a02 * o.a21,
                    n02 = a00 * o.a02 + a01 * o.a12 + a02 * o.a22;
            final double n10 = a10 * o.a00 + a11 * o.a10 + a12 * o.a20,
                    n11 = a10 * o.a01 + a11 * o.a11 + a12 * o.a21,
                    n12 = a10 * o.a02 + a11 * o.a12 + a12 * o.a22;
            final double n20 = a20 * o.a00 + a21 * o.a10 + a22 * o.a20,
                    n21 = a20 * o.a01 + a21 * o.a11 + a22 * o.a21,
                    n22 = a20 * o.a02 + a21 * o.a12 + a22 * o.a22;
            final double u0 = a00 * o.t0 + a01 * o.t1 + a02 * o.t2 + t0,
                    u1 = a10 * o.t0 + a11 * o.t1 + a12 * o.t2 + t1,
                    u2 = a20 * o.t0 + a21 * o.t1 + a22 * o.t2 + t2;
            a00 = n00;
            a01 = n01;
            a02 = n02;
            t0 = u0;
            a10 = n10;
            a11 = n11;
            a12 = n12;
            t1 = u1;
            a20 = n20;
            a21 = n21;
            a22 = n22;
            t2 = u2;
        }

        double px(double x, double y, double z) {
            return a00 * x + a01 * y + a02 * z + t0;
        }

        double py(double x, double y, double z) {
            return a10 * x + a11 * y + a12 * z + t1;
        }

        double pz(double x, double y, double z) {
            return a20 * x + a21 * y + a22 * z + t2;
        }

        double det() {
            return a00 * (a11 * a22 - a12 * a21)
                    + a01 * (a12 * a20 - a10 * a22)
                    + a02 * (a10 * a21 - a11 * a20);
        }

        M prep() {
            c00 = a11 * a22 - a12 * a21;
            c01 = a12 * a20 - a10 * a22;
            c02 = a10 * a21 - a11 * a20;
            c10 = a02 * a21 - a01 * a22;
            c11 = a00 * a22 - a02 * a20;
            c12 = a01 * a20 - a00 * a21;
            c20 = a01 * a12 - a02 * a11;
            c21 = a02 * a10 - a00 * a12;
            c22 = a00 * a11 - a01 * a10;
            sgn = det() < 0 ? -1.0 : 1.0;
            return this;
        }

        float shade(double x, double y, double z) {
            double nx = (c00 * x + c01 * y + c02 * z) * sgn,
                    ny = (c10 * x + c11 * y + c12 * z) * sgn,
                    nz = (c20 * x + c21 * y + c22 * z) * sgn;
            final double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1.0E-12) {
                return 1.0F;
            }
            nx /= len;
            ny /= len;
            nz /= len;
            final double d0 = nx * L0X + ny * L0Y + nz * L0Z, d1 = nx * L1X + ny * L1Y + nz * L1Z;
            final double s = 0.4 + 0.6 * Math.max(0.0, d0) + 0.6 * Math.max(0.0, d1);
            return (float) Math.min(1.0, s);
        }
    }

    private static final double L0X, L0Y, L0Z, L1X, L1Y, L1Z;

    static {
        double l = Math.sqrt(0.2 * 0.2 + 1.0 + 0.7 * 0.7);
        L0X = 0.2 / l;
        L0Y = 1.0 / l;
        L0Z = -0.7 / l;
        L1X = -0.2 / l;
        L1Y = 1.0 / l;
        L1Z = 0.7 / l;
    }

    private static ByteBuffer scratch = direct(STRIDE * 4096);
    private static int sn;
    private static double curOx, curOz;

    private static ByteBuffer direct(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    private static void vtx(double x, double y, double z, float u, float v, int rgba, int light) {
        if ((sn + 1) * STRIDE > scratch.capacity()) {
            final ByteBuffer n = direct(scratch.capacity() * 2);
            scratch.clear();
            n.put(scratch);
            n.clear();
            scratch = n;
        }
        final int at = sn * STRIDE;
        final ByteBuffer b = scratch;
        b.putFloat(at, (float) (x - curOx));
        b.putFloat(at + 4, (float) y);
        b.putFloat(at + 8, (float) (z - curOz));
        b.putFloat(at + 12, u);
        b.putFloat(at + 16, v);
        b.putInt(at + 20, rgba);
        b.putShort(at + 24, (short) light);
        b.putShort(at + 26, (short) (light >>> 16));
        sn++;
    }

    private static void put4(
            double[] p,
            float[] uv,
            double nx,
            double ny,
            double nz,
            M pos,
            M nrm,
            int argb,
            boolean lit,
            boolean flip,
            int light) {
        final float sh = lit ? nrm.shade(nx, ny, nz) : 1.0F;
        final int r = (int) ((argb >> 16 & 255) * sh),
                g = (int) ((argb >> 8 & 255) * sh),
                b = (int) ((argb & 255) * sh);
        final int rgba = r | g << 8 | b << 16 | (argb >>> 24) << 24;
        for (int k = 0; k < 4; k++) {
            final int i = flip ? 4 - k & 3 : k;
            final double x = p[i * 3], y = p[i * 3 + 1], z = p[i * 3 + 2];
            vtx(
                    pos.px(x, y, z),
                    pos.py(x, y, z),
                    pos.pz(x, y, z),
                    uv[i * 2],
                    uv[i * 2 + 1],
                    rgba,
                    light);
        }
    }

    private static final double[] QP = new double[12];
    private static final float[] QU = new float[8];

    private static void model(
            BakedModel model, M pos, M nrm, ItemStack tintStack, boolean flip, int light) {
        for (int d = 0; d < 7; d++) {
            final java.util.List<BakedQuad> list =
                    d < 6 ? model.getQuads(Direction.values()[d]) : model.getQuads();
            for (int i = 0, k = list.size(); i < k; i++) {
                final BakedQuad q = list.get(i);
                final int[] v = q.getVertices();
                for (int j = 0; j < 4; j++) {
                    QP[j * 3] = Float.intBitsToFloat(v[j * 7]);
                    QP[j * 3 + 1] = Float.intBitsToFloat(v[j * 7 + 1]);
                    QP[j * 3 + 2] = Float.intBitsToFloat(v[j * 7 + 2]);
                    QU[j * 2] = Float.intBitsToFloat(v[j * 7 + 4]);
                    QU[j * 2 + 1] = Float.intBitsToFloat(v[j * 7 + 5]);
                }
                int color = -1;
                if (tintStack != null && q.hasTint()) {
                    color =
                            tintStack.getItem().getDisplayColor(tintStack, q.getTintIndex())
                                    | -16777216;
                }
                final int f = q.getFace().getId();
                put4(
                        QP,
                        QU,
                        AoMath.DX[f],
                        AoMath.DY[f],
                        AoMath.DZ[f],
                        pos,
                        nrm,
                        color,
                        true,
                        flip,
                        light);
            }
        }
    }

    private static final class Arena {
        final int ox, oz;
        ByteBuffer shadow;
        int cap, top;
        int[] fOff = new int[16], fLen = new int[16];
        int nf;
        int vbo, vboCap, vao;
        boolean full;
        int dMin = Integer.MAX_VALUE, dMax;
        final ArrayList<Rec> live = new ArrayList<>();
        final int[][] first = new int[4][64];
        final int[][] cnt = new int[4][64];
        final int[] nd = new int[4];
        Identifier[] mapTex = new Identifier[64];
        boolean active;

        Arena(int ox, int oz) {
            this.ox = ox;
            this.oz = oz;
            this.cap = 4096;
            this.shadow = direct(cap * STRIDE);
        }

        int alloc(int n) {
            for (int i = 0; i < nf; i++) {
                if (fLen[i] >= n) {
                    final int o = fOff[i];
                    fOff[i] += n;
                    fLen[i] -= n;
                    if (fLen[i] == 0) {
                        nf--;
                        fOff[i] = fOff[nf];
                        fLen[i] = fLen[nf];
                    }
                    return o;
                }
            }
            if (top + n > cap) {
                int nc = cap;
                while (nc < top + n) {
                    nc *= 2;
                }
                final ByteBuffer s = direct(nc * STRIDE);
                shadow.clear();
                shadow.limit(top * STRIDE);
                s.put(shadow);
                s.clear();
                shadow = s;
                cap = nc;
                full = true;
            }
            final int o = top;
            top += n;
            return o;
        }

        void release(int off, int n) {
            if (n <= 0) {
                return;
            }
            for (int i = 0; i < nf; i++) {
                if (fOff[i] + fLen[i] == off) {
                    off = fOff[i];
                    n += fLen[i];
                    nf--;
                    fOff[i] = fOff[nf];
                    fLen[i] = fLen[nf];
                    i = -1;
                } else if (off + n == fOff[i]) {
                    n += fLen[i];
                    nf--;
                    fOff[i] = fOff[nf];
                    fLen[i] = fLen[nf];
                    i = -1;
                }
            }
            if (off + n == top) {
                top = off;
                return;
            }
            if (nf == fOff.length) {
                fOff = java.util.Arrays.copyOf(fOff, nf * 2);
                fLen = java.util.Arrays.copyOf(fLen, nf * 2);
            }
            fOff[nf] = off;
            fLen[nf++] = n;
        }

        void dirty(int off, int n) {
            if (off < dMin) {
                dMin = off;
            }
            if (off + n > dMax) {
                dMax = off + n;
            }
        }

        void add(int g, int firstV, int count, Identifier tex) {
            int n = nd[g];
            if (n == first[g].length) {
                first[g] = java.util.Arrays.copyOf(first[g], n * 2);
                cnt[g] = java.util.Arrays.copyOf(cnt[g], n * 2);
                if (g == G_MAP) {
                    mapTex = java.util.Arrays.copyOf(mapTex, n * 2);
                }
            }
            first[g][n] = firstV;
            cnt[g][n] = count;
            if (g == G_MAP) {
                mapTex[n] = tex;
            }
            nd[g] = n + 1;
        }

        void upload() {
            if (vbo == 0) {
                vbo = GL15.glGenBuffers();
            }
            GL15.glBindBuffer(34962, vbo);
            if (vboCap < cap) {
                GL15.glBufferData(34962, (long) cap * STRIDE, 35044);
                vboCap = cap;
                full = true;
            }
            int lo = 0, hi = 0;
            if (full) {
                hi = top;
            } else if (dMin < dMax) {
                lo = dMin;
                hi = Math.min(dMax, top);
            }
            if (hi > lo) {
                shadow.clear();
                shadow.limit(hi * STRIDE);
                shadow.position(lo * STRIDE);
                GL15.glBufferSubData(34962, (long) lo * STRIDE, shadow);
                shadow.clear();
            }
            full = false;
            dMin = Integer.MAX_VALUE;
            dMax = 0;
        }
    }

    private static Arena arena(int bx, int bz) {
        final int tx = bx >> 10, tz = bz >> 10;
        final long key = (long) tx << 32 | tz & 0xFFFFFFFFL;
        Arena a = ARENAS.get(key);
        if (a == null) {
            a = new Arena(tx << 10, tz << 10);
            ARENAS.put(key, a);
        }
        return a;
    }

    private static final class Rec {
        int kind;
        Arena arena;
        int off, n, n0, g1;
        Identifier mapTex;
        boolean vanilla, dead, named;
        int seen, lightAt, period, lightVal;
        Object world, stack, motive, bp;
        int rot;
        float yaw;
        double x, y, z;
        int mapRetry;
        int cells;
        int[] cellLight;
        double[] cellX, cellY;
    }

    private static void free(Rec r) {
        if (r == null) {
            return;
        }
        if (r.arena != null && !r.dead) {
            r.arena.release(r.off, r.n);
            r.arena.live.remove(r);
        }
        r.dead = true;
    }

    private static void store(Rec r, Arena a, int n0) {
        final int n = sn;
        r.arena = a;
        r.n = n;
        r.n0 = n0;
        r.off = a.alloc(n);
        scratch.clear();
        scratch.limit(n * STRIDE);
        final ByteBuffer s = a.shadow;
        s.clear();
        s.position(r.off * STRIDE);
        s.put(scratch);
        s.clear();
        scratch.clear();
        a.dirty(r.off, n);
        a.live.add(r);
        r.dead = false;
    }

    private static void rewriteLight(Rec r, int light) {
        final ByteBuffer s = r.arena.shadow;
        for (int i = 0; i < r.n; i++) {
            final int at = (r.off + i) * STRIDE + 24;
            s.putShort(at, (short) light);
            s.putShort(at + 2, (short) (light >>> 16));
        }
        r.arena.dirty(r.off, r.n);
        r.lightVal = light;
    }

    public static void begin() {
        open = !failed;
        touched = 0;
        if (!open) {
            return;
        }
        frameNo = PlayerLod.frame();
        try {
            final Object a =
                    Minecraft.getInstance()
                            .getBlocksAtlas()
                            .getSprite("minecraft:blocks/water_still");
            if (a != anchor) {
                if (anchor != null) {
                    reset();
                }
                anchor = a;
            }
            if ((frameNo & 255) == 0) {
                sweep();
            }
        } catch (Throwable t) {
            fail("begin", t);
        }
    }

    public static void end() {
        if (touched != 0) {
            fail("flush point not reached", null);
        }
        open = false;
    }

    private static void fail(String where, Throwable t) {
        failed = true;
        open = false;
        touched = 0;
        swallow = false;
        grab = false;
        Apex.LOG.warn("Frame / painting engine switched off ({}): {}", where, String.valueOf(t));
    }

    public static void reset() {
        for (Arena a : ARENAS.values()) {
            for (Rec r : a.live) {
                r.dead = true;
            }
            try {
                if (a.vbo != 0) {
                    dev.apex.gl.Del.buffer(a.vbo);
                    if (a.vao != 0) {
                        dev.apex.gl.Del.vao(a.vao);
                        a.vao = 0;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        ARENAS.clear();
        ACTIVE.clear();
    }

    private static void sweep() {
        for (Arena a : ARENAS.values()) {
            for (int i = a.live.size() - 1; i >= 0; i--) {
                final Rec r = a.live.get(i);
                if (frameNo - r.seen > 1200) {
                    a.release(r.off, r.n);
                    a.live.remove(i);
                    r.dead = true;
                }
            }
        }
    }

    private static void touch(Rec r) {
        final Arena a = r.arena;
        if (!a.active) {
            a.active = true;
            ACTIVE.add(a);
        }
        a.add(r.kind == 1 ? G_PAINT : G_MODEL, r.off, r.n0, null);
        if (r.n > r.n0) {
            a.add(r.g1, r.off + r.n0, r.n - r.n0, r.mapTex);
        }
        r.seen = frameNo;
        touched++;
    }

    public static boolean frame(
            ItemFrameEntity fr,
            ItemRenderer ir,
            BlockRenderDispatcher brd,
            ModelIdentifier plain,
            ModelIdentifier mapModel) {
        if (!open) {
            return false;
        }
        try {
            final DecorHolder h = (DecorHolder) (Object) fr;
            Rec r = (Rec) h.apex$rec();
            final ItemStack st = fr.getItemStackInItemFrame();
            final int rot = st == null ? 0 : fr.rotation();
            final BlockPos bp = fr.getBlockPos();
            if (r == null
                    || r.dead
                    || r.stack != st
                    || r.rot != rot
                    || r.yaw != fr.yaw
                    || r.world != fr.world
                    || r.bp != bp
                    || r.mapRetry != 0 && frameNo >= r.mapRetry) {
                free(r);
                r = buildFrame(fr, st, rot, bp, ir, brd, plain, mapModel);
                h.apex$setRec(r);
            }
            if (r.vanilla) {
                return false;
            }
            if (frameNo - r.lightAt >= r.period) {
                r.lightAt = frameNo;
                final int l = fr.getLightLevel(0.0F);
                if (l != r.lightVal) {
                    rewriteLight(r, l);
                }
            }
            touch(r);
            return true;
        } catch (Throwable t) {
            fail("frame", t);
            return false;
        }
    }

    public static boolean named(ItemFrameEntity fr) {
        final Object o = ((DecorHolder) (Object) fr).apex$rec();
        return o != null && ((Rec) o).named;
    }

    private static Rec buildFrame(
            ItemFrameEntity fr,
            ItemStack st,
            int rot,
            BlockPos bp,
            ItemRenderer ir,
            BlockRenderDispatcher brd,
            ModelIdentifier plain,
            ModelIdentifier mapModel) {
        final Rec r = new Rec();
        r.stack = st;
        r.rot = rot;
        r.yaw = fr.yaw;
        r.world = fr.world;
        r.bp = bp;
        r.period = 8 + (ids++ & 7);
        r.lightAt = frameNo;
        r.dead = true;
        r.seen = frameNo;
        final Item item = st == null ? null : st.getItem();
        final boolean map = item == Items.FILLED_MAP;
        r.named = st != null && st.hasCustomHoverName();
        if (net.minecraft.client.render.GameRenderer.anaglyphEnabled
                || item == Items.COMPASS
                || st != null
                        && !map
                        && (st.hasEnchantmentGlint()
                                || item instanceof SkullItem
                                || item == Items.BANNER)) {
            r.vanilla = true;
            return r;
        }
        BakedModel im = null;
        ItemStack one = null;
        if (st != null && !map) {
            one = st.copy();
            one.size = 1;
            im = ir.getModelShaper().getModel(one);
            if (im == null || im.isCustomRenderer()) {
                r.vanilla = true;
                return r;
            }
        }
        SavedMapData data = null;
        if (map) {
            data = Items.FILLED_MAP.getSavedMapData(st, fr.world);
            if (data != null) {
                for (MapDecoration d : data.decorations.values()) {
                    if (d.getType() == 1) {
                        r.vanilla = true;
                        return r;
                    }
                }
                r.mapTex = grabMapTexture(data);
                if (r.mapTex == null) {
                    r.vanilla = true;
                    return r;
                }
            } else {
                r.mapRetry = frameNo + 30;
            }
        }
        final BakedModel frameModel =
                brd.getModelShaper().getManager().getModel(map ? mapModel : plain);
        if (frameModel == null) {
            r.vanilla = true;
            return r;
        }

        curOx = (bp.getX() >> 10) << 10;
        curOz = (bp.getZ() >> 10) << 10;
        final Arena a = arena(bp.getX(), bp.getZ());
        final int light = fr.getLightLevel(0.0F);
        r.lightVal = light;
        sn = 0;

        final M root = new M();
        root.translate(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5);
        root.rotate(180.0F - fr.yaw, 0.0, 1.0, 0.0);
        final M mm = root.copy();
        mm.translate(-0.5, -0.5, -0.5);
        model(frameModel, mm, mm.copy().prep(), null, mm.det() < 0, light);
        final int n0 = sn;

        if (st != null) {
            final M c = root.copy();
            c.translate(0.0, 0.0, 0.4375);
            if (map) {
                c.rotate(rot % 4 * 2 * 360.0F / 8.0F, 0.0, 0.0, 1.0);
                c.rotate(180.0, 0.0, 0.0, 1.0);
                final float s = 0.0078125F;
                c.scale(s, s, s);
                c.translate(-64.0, -64.0, 0.0);
                c.translate(0.0, 0.0, -1.0);
                if (data != null) {
                    final double[] p = {
                        0, 128, -0.01F, 128, 128, -0.01F, 128, 0, -0.01F, 0, 0, -0.01F
                    };
                    final float[] uv = {0, 1, 1, 1, 1, 0, 0, 0};
                    put4(p, uv, 0, 0, 1, c, c, -1, false, c.det() < 0, light);
                    r.g1 = G_MAP;
                }
            } else {
                c.rotate(rot * 360.0F / 8.0F, 0.0, 0.0, 1.0);
                c.scale(0.5, 0.5, 0.5);
                final boolean flip = !im.isGui3d() || st.getItem() instanceof SkullItem;
                if (flip) {
                    c.rotate(180.0, 0.0, 1.0, 0.0);
                }
                final M rel = new M();
                if (!im.isGui3d()) {
                    rel.scale(2.0, 2.0, 2.0);
                }
                final ModelTransformation t =
                        im.getTransformations().get(ModelTransformations.Type.FIXED);
                if (t != ModelTransformation.NONE) {
                    rel.translate(t.translation.x, t.translation.y, t.translation.z);
                    rel.rotate(t.rotation.y, 0.0, 1.0, 0.0);
                    rel.rotate(t.rotation.x, 1.0, 0.0, 0.0);
                    rel.rotate(t.rotation.z, 0.0, 0.0, 1.0);
                    rel.scale(t.scale.x, t.scale.y, t.scale.z);
                }
                rel.scale(0.5, 0.5, 0.5);
                rel.translate(-0.5, -0.5, -0.5);
                final M world = c.copy();
                world.mul(rel);
                model(im, world, rel.copy().prep(), one, world.det() < 0, light);
                r.g1 = G_ITEM;
            }
        }
        store(r, a, n0);
        return r;
    }

    private static Identifier grabMapTexture(SavedMapData data) {
        grabbed = null;
        grab = true;
        swallow = true;
        try {
            Minecraft.getInstance().gameRenderer.getMapRenderer().draw(data, true);
        } finally {
            grab = false;
            swallow = false;
        }
        final Identifier id = grabbed;
        grabbed = null;
        return id;
    }

    public static boolean painting(PaintingEntity p) {
        if (!open) {
            return false;
        }
        try {
            final DecorHolder h = (DecorHolder) (Object) p;
            Rec r = (Rec) h.apex$rec();
            if (r == null
                    || r.dead
                    || r.motive != p.motive
                    || r.yaw != p.yaw
                    || r.world != p.world
                    || r.x != p.x
                    || r.y != p.y
                    || r.z != p.z) {
                free(r);
                r = buildPainting(p);
                h.apex$setRec(r);
            }
            if (r.vanilla) {
                return false;
            }
            if (frameNo - r.lightAt >= r.period) {
                r.lightAt = frameNo;
                refreshPaintingLight(r, p);
            }
            touch(r);
            return true;
        } catch (Throwable t) {
            fail("painting", t);
            return false;
        }
    }

    private static int cellLight(PaintingEntity p, double cx, double cy) {
        int i = MathHelper.floor(p.x),
                j = MathHelper.floor(p.y + cy / 16.0),
                k = MathHelper.floor(p.z);
        final Direction dir = p.direction;
        if (dir == Direction.NORTH) {
            i = MathHelper.floor(p.x + cx / 16.0);
        } else if (dir == Direction.WEST) {
            k = MathHelper.floor(p.z - cx / 16.0);
        } else if (dir == Direction.SOUTH) {
            i = MathHelper.floor(p.x - cx / 16.0);
        } else if (dir == Direction.EAST) {
            k = MathHelper.floor(p.z + cx / 16.0);
        }
        return p.world.getLightColor(new BlockPos(i, j, k), 0);
    }

    private static void refreshPaintingLight(Rec r, PaintingEntity p) {
        final ByteBuffer s = r.arena.shadow;
        boolean any = false;
        for (int c = 0; c < r.cells; c++) {
            final int l = cellLight(p, r.cellX[c], r.cellY[c]);
            if (l != r.cellLight[c]) {
                r.cellLight[c] = l;
                for (int i = 0; i < 24; i++) {
                    final int at = (r.off + c * 24 + i) * STRIDE + 24;
                    s.putShort(at, (short) l);
                    s.putShort(at + 2, (short) (l >>> 16));
                }
                any = true;
            }
        }
        if (any) {
            r.arena.dirty(r.off, r.n);
        }
    }

    private static Rec buildPainting(PaintingEntity p) {
        final Rec r = new Rec();
        r.kind = 1;
        r.motive = p.motive;
        r.yaw = p.yaw;
        r.world = p.world;
        r.x = p.x;
        r.y = p.y;
        r.z = p.z;
        r.period = 8 + (ids++ & 7);
        r.lightAt = frameNo;
        r.dead = true;
        r.seen = frameNo;
        if (net.minecraft.client.render.GameRenderer.anaglyphEnabled
                || p.motive == null
                || p.direction == null) {
            r.vanilla = true;
            return r;
        }
        final PaintingEntity.Motive m = p.motive;
        final int w = m.width, h = m.height, k = m.widthOffset, l = m.heightOffset;
        curOx = (MathHelper.floor(p.x) >> 10) << 10;
        curOz = (MathHelper.floor(p.z) >> 10) << 10;
        final Arena a = arena(MathHelper.floor(p.x), MathHelper.floor(p.z));
        final M pos = new M();
        pos.translate(p.x, p.y, p.z);
        pos.rotate(180.0F - p.yaw, 0.0, 1.0, 0.0);
        pos.scale(0.0625, 0.0625, 0.0625);
        pos.prep();
        final boolean flip = pos.det() < 0;
        final int cw = w / 16, ch = h / 16;
        r.cells = cw * ch;
        r.cellLight = new int[r.cells];
        r.cellX = new double[r.cells];
        r.cellY = new double[r.cells];
        sn = 0;
        final float f = -w / 2.0F,
                g = -h / 2.0F,
                hh = 0.5F,
                mm = 0.75F,
                nn = 0.8125F,
                oo = 0.0F,
                pp = 0.0625F,
                qq = 0.75F,
                rr = 0.8125F,
                ss = 0.001953125F,
                tt = 0.001953125F,
                uu = 0.7519531F,
                vv = 0.7519531F,
                ww = 0.0F,
                xx = 0.0625F;
        final double[] P = new double[12];
        final float[] U = new float[8];
        int cell = 0;
        for (int y = 0; y < cw; y++) {
            for (int z = 0; z < ch; z++, cell++) {
                final float aa = f + (y + 1) * 16,
                        ab = f + y * 16,
                        ac = g + (z + 1) * 16,
                        ad = g + z * 16;
                final float ae = (k + w - y * 16) / 256.0F, af = (k + w - (y + 1) * 16) / 256.0F;
                final float ag = (l + h - z * 16) / 256.0F, ah = (l + h - (z + 1) * 16) / 256.0F;
                r.cellX[cell] = -w / 2.0 + y * 16 + 8;
                r.cellY[cell] = -h / 2.0 + z * 16 + 8;
                final int light = cellLight(p, r.cellX[cell], r.cellY[cell]);
                r.cellLight[cell] = light;
                set(
                        P, U, aa, ad, -hh, af, ag, ab, ad, -hh, ae, ag, ab, ac, -hh, ae, ah, aa, ac,
                        -hh, af, ah);
                put4(P, U, 0, 0, -1, pos, pos, -1, true, flip, light);
                set(
                        P, U, aa, ac, hh, mm, oo, ab, ac, hh, nn, oo, ab, ad, hh, nn, pp, aa, ad,
                        hh, mm, pp);
                put4(P, U, 0, 0, 1, pos, pos, -1, true, flip, light);
                set(
                        P, U, aa, ac, -hh, qq, ss, ab, ac, -hh, rr, ss, ab, ac, hh, rr, tt, aa, ac,
                        hh, qq, tt);
                put4(P, U, 0, 1, 0, pos, pos, -1, true, flip, light);
                set(
                        P, U, aa, ad, hh, qq, ss, ab, ad, hh, rr, ss, ab, ad, -hh, rr, tt, aa, ad,
                        -hh, qq, tt);
                put4(P, U, 0, -1, 0, pos, pos, -1, true, flip, light);
                set(
                        P, U, aa, ac, hh, vv, ww, aa, ad, hh, vv, xx, aa, ad, -hh, uu, xx, aa, ac,
                        -hh, uu, ww);
                put4(P, U, -1, 0, 0, pos, pos, -1, true, flip, light);
                set(
                        P, U, ab, ac, -hh, vv, ww, ab, ad, -hh, vv, xx, ab, ad, hh, uu, xx, ab, ac,
                        hh, uu, ww);
                put4(P, U, 1, 0, 0, pos, pos, -1, true, flip, light);
            }
        }
        store(r, a, sn);
        return r;
    }

    private static void set(
            double[] p,
            float[] uv,
            float x0,
            float y0,
            float z0,
            float u0,
            float v0,
            float x1,
            float y1,
            float z1,
            float u1,
            float v1,
            float x2,
            float y2,
            float z2,
            float u2,
            float v2,
            float x3,
            float y3,
            float z3,
            float u3,
            float v3) {
        p[0] = x0;
        p[1] = y0;
        p[2] = z0;
        uv[0] = u0;
        uv[1] = v0;
        p[3] = x1;
        p[4] = y1;
        p[5] = z1;
        uv[2] = u1;
        uv[3] = v1;
        p[6] = x2;
        p[7] = y2;
        p[8] = z2;
        uv[4] = u2;
        uv[5] = v2;
        p[9] = x3;
        p[10] = y3;
        p[11] = z3;
        uv[6] = u3;
        uv[7] = v3;
    }

    private static IntBuffer fb = org.lwjgl.BufferUtils.createIntBuffer(256);
    private static IntBuffer cb = org.lwjgl.BufferUtils.createIntBuffer(256);

    private static void multi(Arena a, int g) {
        final int n = a.nd[g];
        if (n == 0) {
            return;
        }
        if (fb.capacity() < n) {
            fb = org.lwjgl.BufferUtils.createIntBuffer(n * 2);
            cb = org.lwjgl.BufferUtils.createIntBuffer(n * 2);
        }
        fb.clear();
        cb.clear();
        fb.put(a.first[g], 0, n);
        cb.put(a.cnt[g], 0, n);
        fb.flip();
        cb.flip();
        GL14.glMultiDrawArrays(GL11.GL_QUADS, fb, cb);
    }

    public static void flush() {
        if (!open || touched == 0) {
            return;
        }
        open = false;
        final int prevBuffer = Bindings.arrayBuffer();
        final int prevClient = Bindings.clientTexture();
        boolean pushed = false;
        try {
            final TextureManager tm = BlockEntityRenderDispatcher.INSTANCE.textureManager;
            if (tm == null) {
                return;
            }
            GlStateManager.disableLighting();
            GlStateManager.enableAlphaTest();
            GlStateManager.alphaFunc(516, 0.1F);
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.pushMatrix();
            pushed = true;
            for (int i = 0, k = ACTIVE.size(); i < k; i++) {
                drawArena(ACTIVE.get(i), tm);
            }
        } catch (Throwable t) {
            fail("draw", t);
        } finally {
            try {
                if (pushed) {
                    GlStateManager.popMatrix();
                }
                GL13.glClientActiveTexture(prevClient);
                GL15.glBindBuffer(34962, prevBuffer);
                GlStateManager.disableBlend();
                GlStateManager.enableAlphaTest();
                GlStateManager.alphaFunc(516, 0.1F);
                GlStateManager.clearColor();
                GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.enableLighting();
            } catch (Throwable ignored) {
            }
            for (int i = 0, k = ACTIVE.size(); i < k; i++) {
                final Arena a = ACTIVE.get(i);
                a.active = false;
                a.nd[0] = a.nd[1] = a.nd[2] = a.nd[3] = 0;
            }
            ACTIVE.clear();
            touched = 0;
        }
    }

    private static void drawArena(Arena a, TextureManager tm) {
        a.upload();
        GlStateManager.pushMatrix();
        GlStateManager.translated(
                a.ox - BlockEntityRenderDispatcher.offsetX,
                -BlockEntityRenderDispatcher.offsetY,
                a.oz - BlockEntityRenderDispatcher.offsetZ);
        final int prevVao = Bindings.vao();
        final int prevClient = Bindings.clientTexture();
        if (a.vao == 0) {
            a.vao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(a.vao);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, STRIDE, 0L);
            GL11.glEnableClientState(32884);
            GL13.glClientActiveTexture(33984);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, STRIDE, 12L);
            GL11.glEnableClientState(32888);
            GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, STRIDE, 20L);
            GL11.glEnableClientState(32886);
            GL13.glClientActiveTexture(33985);
            GL11.glTexCoordPointer(2, GL11.GL_SHORT, STRIDE, 24L);
            GL11.glEnableClientState(32888);
            GL13.glClientActiveTexture(prevClient);
        } else {
            GL30.glBindVertexArray(a.vao);
        }
        try {
            if (a.nd[G_MODEL] > 0) {
                tm.bind(TextureAtlas.BLOCKS_LOCATION);
                multi(a, G_MODEL);
            }
            if (a.nd[G_ITEM] > 0) {
                tm.bind(TextureAtlas.BLOCKS_LOCATION);
                tm.get(TextureAtlas.BLOCKS_LOCATION).pushFilter(false, false);
                GlStateManager.enableBlend();
                GlStateManager.blendFuncSeparate(770, 771, 1, 0);
                try {
                    multi(a, G_ITEM);
                } finally {
                    GlStateManager.disableBlend();
                    tm.bind(TextureAtlas.BLOCKS_LOCATION);
                    tm.get(TextureAtlas.BLOCKS_LOCATION).popFilter();
                }
            }
            if (a.nd[G_PAINT] > 0) {
                tm.bind(PAINTINGS);
                multi(a, G_PAINT);
            }
            if (a.nd[G_MAP] > 0) {
                GlStateManager.enableBlend();
                GlStateManager.blendFuncSeparate(1, 771, 0, 1);
                GlStateManager.disableAlphaTest();
                try {
                    for (int i = 0; i < a.nd[G_MAP]; i++) {
                        final Identifier tex = a.mapTex[i];
                        if (tm.get(tex) == null) {
                            continue;
                        }
                        tm.bind(tex);
                        GL11.glDrawArrays(GL11.GL_QUADS, a.first[G_MAP][i], a.cnt[G_MAP][i]);
                    }
                } finally {
                    GlStateManager.enableAlphaTest();
                    GlStateManager.disableBlend();
                }
            }
        } finally {
            GL30.glBindVertexArray(prevVao);
            GlStateManager.popMatrix();
        }
    }
}
