package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.terrain.Mesh;
import java.nio.IntBuffer;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Block;
import net.minecraft.block.CobwebBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LiquidBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TorchBlock;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.client.resource.model.WeightedBakedModel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldView;

public final class PlantMesh {
    private static volatile Object anchor;
    private static volatile boolean failed;
    private static final ConcurrentHashMap<BlockState, Template> TPL = new ConcurrentHashMap<>(512);
    private static final Direction[] DIRS = Direction.values();

    private static final ClassValue<Boolean> ELIGIBLE =
            new ClassValue<>() {
                @Override
                protected Boolean computeValue(Class<?> c) {
                    if (!c.getName().startsWith("net.minecraft.")
                            || LiquidBlock.class.isAssignableFrom(c)) {
                        return Boolean.FALSE;
                    }
                    final boolean family =
                            PlantBlock.class.isAssignableFrom(c)
                                    || SugarCaneBlock.class.isAssignableFrom(c)
                                    || TorchBlock.class.isAssignableFrom(c)
                                    || AbstractRailBlock.class.isAssignableFrom(c)
                                    || LadderBlock.class.isAssignableFrom(c)
                                    || RedstoneWireBlock.class.isAssignableFrom(c)
                                    || CobwebBlock.class.isAssignableFrom(c);
                    return family && BlockMesh.plainLight(c);
                }
            };

    private static final ClassValue<Boolean> VIRTUAL =
            new ClassValue<>() {
                @Override
                protected Boolean computeValue(Class<?> type) {
                    for (Class<?> c = type; c != null && c != Block.class; c = c.getSuperclass()) {
                        for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                            final Class<?>[] p = m.getParameterTypes();
                            if (m.getReturnType() == BlockState.class
                                    && p.length == 3
                                    && p[0] == BlockState.class
                                    && p[1] == WorldView.class
                                    && p[2] == BlockPos.class
                                    && !java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                                return Boolean.TRUE;
                            }
                        }
                    }
                    return Boolean.FALSE;
                }
            };

    private static final class Template {
        final Object anchor;
        int n = -1;
        boolean ao;
        float[] px;
        int[] uv;
        int[] col;
        byte[] face;
        byte[] tint;
        byte[] ldir;
        boolean[] b0, b1;
        float[][] fs;

        Template(Object anchor) {
            this.anchor = anchor;
        }
    }

    private final BlockMesh bm;
    private int[] out = new int[28 * 8];
    private IntBuffer buf = IntBuffer.wrap(out);
    private final float[] bright = new float[4];
    private final int[] lmap = new int[4];
    private final float[] wt = new float[16];

    PlantMesh(BlockMesh bm) {
        this.bm = bm;
    }

    static void sync(Object a) {
        if (a != anchor) {
            anchor = a;
            TPL.clear();
        }
    }

    public boolean mesh(
            BlockRenderDispatcher dispatcher,
            Block block,
            BlockState state,
            BlockPos pos,
            int x,
            int y,
            int z,
            Mesh sink,
            int layer) {
        if (failed) {
            return false;
        }
        final Class<?> cls = block.getClass();
        if (!ELIGIBLE.get(cls)) {
            return false;
        }
        try {
            if (GameRenderer.anaglyphEnabled || block.getRenderType() != 3) {
                return false;
            }
            final WorldView world = this.bm.world();
            final BlockState st =
                    VIRTUAL.get(cls) ? block.resolveVirtualProperties(state, world, pos) : state;
            final Object an = anchor;
            Template t = TPL.get(st);
            if (t == null || t.anchor != an) {
                t = this.build(dispatcher, block, state, st, pos, an);
                TPL.put(st, t);
            }
            final int n = t.n;
            if (n < 0) {
                return false;
            }
            if (n == 0) {
                return true;
            }

            final int ox = this.bm.ox(), oy = this.bm.oy(), oz = this.bm.oz();
            final int rx = x - ox, ry = y - oy, rz = z - oz;
            final boolean smooth =
                    t.ao && block.getLightLevel() == 0 && Minecraft.isAmbientOcclusionEnabled();

            double bx = x, by = y, bz = z;
            final Block.OffsetType ot = block.getOffsetType();
            if (ot != Block.OffsetType.NONE) {
                long l;
                if (smooth) {
                    l = MathHelper.hashCode(pos);
                } else {
                    l = x * 3129871 ^ z * 116129781L;
                    l = l * l * 42317861L + l * 11L;
                }
                bx += ((float) (l >> 16 & 15L) / 15.0F - 0.5) * 0.5;
                bz += ((float) (l >> 24 & 15L) / 15.0F - 0.5) * 0.5;
                if (ot == Block.OffsetType.XYZ) {
                    by += ((float) (l >> 20 & 15L) / 15.0F - 1.0) * 0.2;
                }
            }
            final float fx = (float) (bx - ox), fy = (float) (by - oy), fz = (float) (bz - oz);

            if (this.out.length < n * 28) {
                this.out = new int[n * 28];
                this.buf = IntBuffer.wrap(this.out);
            }
            final int[] a = this.out;
            final float[] px = t.px;
            final int[] uv = t.uv;

            float r0 = 0, g0 = 0, b0 = 0, r1 = 0, g1 = 0, b1 = 0;
            boolean h0 = false, h1 = false;
            int own = Integer.MIN_VALUE;

            for (int q = 0; q < n; q++) {
                final int at = q * 28;
                final int tn = t.tint[q];
                float tr = 1.0F, tg = 1.0F, tb = 1.0F;
                if (tn == 0) {
                    if (!h0) {
                        final int c = block.getColor(world, pos, 0);
                        r0 = (c >> 16 & 0xFF) / 255.0F;
                        g0 = (c >> 8 & 0xFF) / 255.0F;
                        b0 = (c & 0xFF) / 255.0F;
                        h0 = true;
                    }
                    tr = r0;
                    tg = g0;
                    tb = b0;
                } else if (tn == 1) {
                    if (!h1) {
                        final int c = block.getColor(world, pos, 1);
                        r1 = (c >> 16 & 0xFF) / 255.0F;
                        g1 = (c >> 8 & 0xFF) / 255.0F;
                        b1 = (c & 0xFF) / 255.0F;
                        h1 = true;
                    }
                    tr = r1;
                    tg = g1;
                    tb = b1;
                }

                final int base = t.col[q];
                final int pq = q * 12, uq = q * 8;
                if (smooth) {
                    AoMath.compute(
                            this.bm,
                            rx,
                            ry,
                            rz,
                            t.face[q],
                            t.fs[q],
                            t.b0[q],
                            t.b1[q],
                            this.bright,
                            this.lmap,
                            this.wt);
                    for (int j = 0; j < 4; j++) {
                        final int v = at + j * 7;
                        a[v] = Float.floatToRawIntBits(fx + px[pq + j * 3]);
                        a[v + 1] = Float.floatToRawIntBits(fy + px[pq + j * 3 + 1]);
                        a[v + 2] = Float.floatToRawIntBits(fz + px[pq + j * 3 + 2]);
                        final float br = this.bright[j];
                        a[v + 3] =
                                tn >= 0
                                        ? mul(base, br * tr, br * tg, br * tb)
                                        : mul(base, br, br, br);
                        a[v + 4] = uv[uq + j * 2];
                        a[v + 5] = uv[uq + j * 2 + 1];
                        a[v + 6] = this.lmap[j];
                    }
                } else {
                    final int ld = t.ldir[q];
                    final int light;
                    if (ld < 0) {
                        if (own == Integer.MIN_VALUE) {
                            own = this.bm.light(rx, ry, rz);
                        }
                        light = own;
                    } else {
                        light =
                                this.bm.light(
                                        rx + AoMath.DX[ld], ry + AoMath.DY[ld], rz + AoMath.DZ[ld]);
                    }
                    final int color = tn >= 0 ? mul(base, tr, tg, tb) : base;
                    for (int j = 0; j < 4; j++) {
                        final int v = at + j * 7;
                        a[v] = Float.floatToRawIntBits(fx + px[pq + j * 3]);
                        a[v + 1] = Float.floatToRawIntBits(fy + px[pq + j * 3 + 1]);
                        a[v + 2] = Float.floatToRawIntBits(fz + px[pq + j * 3 + 2]);
                        a[v + 3] = color;
                        a[v + 4] = uv[uq + j * 2];
                        a[v + 5] = uv[uq + j * 2 + 1];
                        a[v + 6] = light;
                    }
                }
            }
            sink.push(this.buf, n * 4, layer);
            return true;
        } catch (Throwable th) {
            failed = true;
            Apex.LOG.warn("Plant meshing failed and is switched off: {}", th.toString());
            return false;
        }
    }

    private static int mul(int k, float f, float g, float h) {
        final int l = (int) ((k & 0xFF) * f);
        final int m = (int) ((k >> 8 & 0xFF) * g);
        final int n = (int) ((k >> 16 & 0xFF) * h);
        return (k & -16777216) | n << 16 | m << 8 | l;
    }

    private Template build(
            BlockRenderDispatcher d,
            Block block,
            BlockState original,
            BlockState st,
            BlockPos pos,
            Object an) {
        final Template t = new Template(an);
        try {
            if (block.isFullCube()
                    || d.getModelShaper().getModel(st) instanceof WeightedBakedModel) {
                return t;
            }
            final BakedModel model = d.getModel(original, this.bm.world(), pos);
            for (int i = 0; i < 6; i++) {
                if (!model.getQuads(DIRS[i]).isEmpty()) {
                    return t;
                }
            }
            final List<BakedQuad> list = model.getQuads();
            final int n = list.size();
            if (n > 16) {
                return t;
            }
            final float[] px = new float[n * 12];
            final int[] uv = new int[n * 8];
            final int[] col = new int[n];
            final byte[] face = new byte[n], tint = new byte[n], ldir = new byte[n];
            final boolean[] b0 = new boolean[n], b1 = new boolean[n];
            final float[][] fs = new float[n][12];
            final boolean[] bits = new boolean[2];
            for (int q = 0; q < n; q++) {
                final BakedQuad bq = list.get(q);
                final int[] v = bq.getVertices();
                if (v.length != 28) {
                    return t;
                }
                final int ti = bq.hasTint() ? bq.getTintIndex() : -1;
                if (ti > 1) {
                    return t;
                }
                for (int j = 1; j < 4; j++) {
                    if (v[j * 7 + 3] != v[3]) {
                        return t;
                    }
                }
                final int f = bq.getFace().getId();
                AoMath.faceShape(false, v, f, fs[q], bits);
                for (int j = 0; j < 4; j++) {
                    px[q * 12 + j * 3] = Float.intBitsToFloat(v[j * 7]);
                    px[q * 12 + j * 3 + 1] = Float.intBitsToFloat(v[j * 7 + 1]);
                    px[q * 12 + j * 3 + 2] = Float.intBitsToFloat(v[j * 7 + 2]);
                    uv[q * 8 + j * 2] = v[j * 7 + 4];
                    uv[q * 8 + j * 2 + 1] = v[j * 7 + 5];
                }
                col[q] = v[3];
                face[q] = (byte) f;
                tint[q] = (byte) ti;
                b0[q] = bits[0];
                b1[q] = bits[1];
                ldir[q] = (byte) (bits[0] ? f : -1);
            }
            t.px = px;
            t.uv = uv;
            t.col = col;
            t.face = face;
            t.tint = tint;
            t.ldir = ldir;
            t.b0 = b0;
            t.b1 = b1;
            t.fs = fs;
            t.ao = model.useAmbientOcclusion();
            t.n = n;
        } catch (Throwable th) {
        }
        return t;
    }
}
