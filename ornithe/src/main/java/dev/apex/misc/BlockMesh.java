package dev.apex.misc;

import com.mojang.blaze3d.platform.TextureUtil;
import dev.apex.Apex;
import dev.apex.terrain.Mesh;
import java.nio.IntBuffer;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.LiquidBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldView;

public final class BlockMesh implements AoMath.Src {
    private static final ThreadLocal<BlockMesh> LOCAL = ThreadLocal.withInitial(BlockMesh::new);
    private static volatile boolean failed;
    private static volatile boolean liquidFailed;
    private static final net.minecraft.block.material.Material WATER =
            net.minecraft.block.material.Material.WATER;
    private static final net.minecraft.block.material.Material LAVA =
            net.minecraft.block.material.Material.LAVA;

    private static final int N = 20;
    private static final int SIZE = N * N * N;
    private static final Direction[] DIRS = Direction.values();

    private int gen;
    private final int[] stateGen = new int[SIZE];
    private final int[] lightGen = new int[SIZE];
    private final byte[] flag = new byte[SIZE];
    private final float[] ao = new float[SIZE];
    private final int[] level = new int[SIZE];
    private final int[] light = new int[SIZE];
    private final net.minecraft.block.material.Material[] mat =
            new net.minecraft.block.material.Material[SIZE];
    private final byte[] lvl = new byte[SIZE];
    private final int[] rawGen = new int[SIZE];
    private final int[] raw = new int[SIZE];
    private final int[][] hGen = new int[2][SIZE];
    private final float[][] hVal = new float[2][SIZE];
    private final TextureAtlasSprite[] sprW = new TextureAtlasSprite[2],
            sprL = new TextureAtlasSprite[2];

    public final PlantMesh plants = new PlantMesh(this);

    private WorldView region;
    private int ox, oy, oz;
    private final BlockPos.Mutable mp = new BlockPos.Mutable();
    private final BlockPos.Mutable mq = new BlockPos.Mutable();

    private int[] out = new int[28 * 64];
    private IntBuffer buf = IntBuffer.wrap(out);
    private int n;
    private final float[] fs = new float[12];
    private final float[] bright = new float[4];
    private final int[] lmap = new int[4];
    private final float[] wt = new float[16];
    private final boolean[] bits = new boolean[2];

    public static BlockMesh begin(WorldView region, int ox, int oy, int oz) {
        final BlockMesh m = LOCAL.get();
        m.region = region;
        m.ox = ox;
        m.oy = oy;
        m.oz = oz;
        if (++m.gen == 0) {
            java.util.Arrays.fill(m.stateGen, 0);
            java.util.Arrays.fill(m.lightGen, 0);
            java.util.Arrays.fill(m.rawGen, 0);
            java.util.Arrays.fill(m.hGen[0], 0);
            java.util.Arrays.fill(m.hGen[1], 0);
            m.gen = 1;
        }
        try {
            final net.minecraft.client.render.texture.TextureAtlas atlas =
                    Minecraft.getInstance().getBlocksAtlas();
            m.sprL[0] = atlas.getSprite("minecraft:blocks/lava_still");
            m.sprL[1] = atlas.getSprite("minecraft:blocks/lava_flow");
            m.sprW[0] = atlas.getSprite("minecraft:blocks/water_still");
            m.sprW[1] = atlas.getSprite("minecraft:blocks/water_flow");
        } catch (Throwable t) {
            m.sprW[0] = null;
        }
        try {
            PlantMesh.sync(
                    Minecraft.getInstance()
                            .getBlocksAtlas()
                            .getSprite("minecraft:blocks/water_still"));
        } catch (Throwable t) {
            PlantMesh.sync(null);
        }
        return m;
    }

    public WorldView world() {
        return this.region;
    }

    public int ox() {
        return this.ox;
    }

    public int oy() {
        return this.oy;
    }

    public int oz() {
        return this.oz;
    }

    public static boolean plainLight(Class<?> c) {
        return PLAIN_LIGHT.get(c);
    }

    private static int cell(int x, int y, int z) {
        return ((y + 2) * N + (z + 2)) * N + x + 2;
    }

    public static int cellIndex(int x, int y, int z) {
        return cell(x, y, z);
    }

    public void exportCells(int[] dst) {
        for (int y = -2; y < 18; y++) {
            for (int z = -2; z < 18; z++) {
                for (int x = -2; x < 18; x++) {
                    final int c = state(x, y, z);
                    final int o = c * 4;
                    dst[o] = light(x, y, z);
                    dst[o + 1] |=
                            ((flag[c] & 1) != 0 ? 1 << 16 : 0) | ((flag[c] & 2) != 0 ? 1 << 17 : 0);
                    dst[o + 2] = Float.floatToRawIntBits(ao[c]);
                }
            }
        }
    }

    private int state(int x, int y, int z) {
        final int c = cell(x, y, z);
        if (stateGen[c] != gen) {
            this.mp.set(this.ox + x, this.oy + y, this.oz + z);
            final BlockState bs = this.region.getBlockState(this.mp);
            final Block b = bs.getBlock();
            flag[c] =
                    (byte)
                            ((b.isOpaqueCube() ? 1 : 0)
                                    | (b.isTranslucent() ? 2 : 0)
                                    | (b instanceof SlabBlock ? 4 : 0)
                                    | (b.isOpaque() ? 8 : 0));
            mat[c] = b.getMaterial();
            lvl[c] = (byte) (b instanceof LiquidBlock ? bs.get(LiquidBlock.LEVEL) : -1);
            ao[c] = b.getAmbientOcclusionLight();
            level[c] = b.getLightLevel();
            stateGen[c] = gen;
        }
        return c;
    }

    @Override
    public int light(int x, int y, int z) {
        final int c = state(x, y, z);
        if (lightGen[c] != gen) {
            this.mp.set(this.ox + x, this.oy + y, this.oz + z);
            int i = this.region.getLightColor(this.mp, level[c]);
            if (i == 0 && (flag[c] & 4) != 0) {
                this.mp.set(this.ox + x, this.oy + y - 1, this.oz + z);
                i =
                        this.region.getLightColor(
                                this.mp,
                                this.region.getBlockState(this.mp).getBlock().getLightLevel());
            }
            light[c] = i;
            lightGen[c] = gen;
        }
        return light[c];
    }

    @Override
    public float ao(int x, int y, int z) {
        return ao[state(x, y, z)];
    }

    @Override
    public boolean translucent(int x, int y, int z) {
        return (flag[state(x, y, z)] & 2) != 0;
    }

    @Override
    public boolean opaque(int x, int y, int z) {
        return (flag[state(x, y, z)] & 1) != 0;
    }

    public boolean enclosed(int x, int y, int z) {
        return opaque(x, y, z)
                && opaque(x - 1, y, z)
                && opaque(x + 1, y, z)
                && opaque(x, y - 1, z)
                && opaque(x, y + 1, z)
                && opaque(x, y, z - 1)
                && opaque(x, y, z + 1);
    }

    private static final ClassValue<Boolean> PLAIN_LIGHT =
            new ClassValue<>() {
                @Override
                protected Boolean computeValue(Class<?> type) {
                    if (net.minecraft.block.LiquidBlock.class.isAssignableFrom(type)) {
                        return Boolean.FALSE;
                    }
                    for (Class<?> c = type; c != null && c != Block.class; c = c.getSuperclass()) {
                        if (c == StairsBlock.class) {
                            continue;
                        }
                        for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                            final Class<?>[] p = m.getParameterTypes();
                            if (m.getReturnType() == int.class
                                    && p.length == 2
                                    && p[0] == WorldView.class
                                    && p[1] == BlockPos.class
                                    && !java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                                return Boolean.FALSE;
                            }
                        }
                    }
                    return Boolean.TRUE;
                }
            };

    public boolean mesh(
            BlockRenderDispatcher dispatcher,
            BlockState state,
            BlockPos pos,
            int x,
            int y,
            int z,
            Mesh sink,
            int layer) {
        final Block block = state.getBlock();
        if ((!failed && !liquidFailed && block.getRenderType() == 1)
                && sprW[0] != null
                && block instanceof LiquidBlock
                && block.getClass().getName().startsWith("net.minecraft.")) {
            try {
                final net.minecraft.block.material.Material lm = block.getMaterial();
                if (lm == WATER || lm == LAVA) {
                    this.liquid((LiquidBlock) block, pos, x, y, z);
                    if (this.n > 0) {
                        sink.push(this.buf, this.n / 7, layer);
                    }
                    return true;
                }
            } catch (Throwable t) {
                liquidFailed = true;
                Apex.LOG.warn("Fast liquid meshing failed and is switched off: {}", t.toString());
            }
            return false;
        }
        if (failed || block.getRenderType() != 3 || !PLAIN_LIGHT.get(block.getClass())) {
            return false;
        }
        try {
            final BakedModel model = dispatcher.getModel(state, this.region, pos);
            block.updateShape(this.region, pos);
            if (!this.build(block, model, pos, x, y, z)) {
                return false;
            }
            if (this.n > 0) {
                sink.push(this.buf, this.n / 7, layer);
            }
            return true;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Fast block meshing failed and is switched off: {}", t.toString());
            return false;
        }
    }

    public boolean build(Block block, BakedModel model, BlockPos pos, int x, int y, int z) {
        this.n = 0;
        final int rx = x - this.ox, ry = y - this.oy, rz = z - this.oz;
        final boolean full = block.isFullCube();
        final boolean smooth =
                Minecraft.isAmbientOcclusionEnabled()
                        && block.getLightLevel() == 0
                        && model.useAmbientOcclusion();
        return smooth
                ? this.smooth(block, model, pos, x, y, z, rx, ry, rz, full)
                : this.flat(block, model, pos, x, y, z, rx, ry, rz, full);
    }

    public int[] data() {
        return this.out;
    }

    public int count() {
        return this.n;
    }

    private int[] room() {
        if (this.n + 28 > this.out.length) {
            this.out = java.util.Arrays.copyOf(this.out, this.out.length * 2);
            this.buf = IntBuffer.wrap(this.out);
        }
        return this.out;
    }

    private boolean smooth(
            Block block,
            BakedModel model,
            BlockPos pos,
            int x,
            int y,
            int z,
            int rx,
            int ry,
            int rz,
            boolean full) {
        double bx = x, by = y, bz = z;
        final Block.OffsetType ot = block.getOffsetType();
        if (ot != Block.OffsetType.NONE) {
            final long l = MathHelper.hashCode(pos);
            bx += ((float) (l >> 16 & 15L) / 15.0F - 0.5) * 0.5;
            bz += ((float) (l >> 24 & 15L) / 15.0F - 0.5) * 0.5;
            if (ot == Block.OffsetType.XYZ) {
                by += ((float) (l >> 20 & 15L) / 15.0F - 1.0) * 0.2;
            }
        }
        bx -= this.ox;
        by -= this.oy;
        bz -= this.oz;
        for (int d = 0; d < 6; d++) {
            final List<BakedQuad> list = model.getQuads(DIRS[d]);
            if (!list.isEmpty()) {
                this.mq.set(x + AoMath.DX[d], y + AoMath.DY[d], z + AoMath.DZ[d]);
                if (block.shouldRenderFace(this.region, this.mq, DIRS[d])
                        && !this.smoothQuads(block, pos, list, rx, ry, rz, full, bx, by, bz)) {
                    return false;
                }
            }
        }
        final List<BakedQuad> general = model.getQuads();
        return general.isEmpty()
                || this.smoothQuads(block, pos, general, rx, ry, rz, full, bx, by, bz);
    }

    private boolean smoothQuads(
            Block block,
            BlockPos pos,
            List<BakedQuad> list,
            int rx,
            int ry,
            int rz,
            boolean full,
            double bx,
            double by,
            double bz) {
        for (int i = 0, k = list.size(); i < k; i++) {
            final BakedQuad q = list.get(i);
            final int[] v = q.getVertices();
            if (v.length != 28) {
                return false;
            }
            final int face = q.getFace().getId();
            final int[] a = this.room();
            final int at = this.n;
            System.arraycopy(v, 0, a, at, 28);
            AoMath.faceShape(full, v, face, this.fs, this.bits);
            AoMath.compute(
                    this,
                    rx,
                    ry,
                    rz,
                    face,
                    this.fs,
                    this.bits[0],
                    this.bits[1],
                    this.bright,
                    this.lmap,
                    this.wt);
            a[at + 6] = this.lmap[0];
            a[at + 13] = this.lmap[1];
            a[at + 20] = this.lmap[2];
            a[at + 27] = this.lmap[3];
            float tr = 1.0F, tg = 1.0F, tb = 1.0F;
            if (q.hasTint()) {
                int c = block.getColor(this.region, pos, q.getTintIndex());
                if (GameRenderer.anaglyphEnabled) {
                    c = TextureUtil.getAnaglyphColor(c);
                }
                tr = (c >> 16 & 0xFF) / 255.0F;
                tg = (c >> 8 & 0xFF) / 255.0F;
                tb = (c & 0xFF) / 255.0F;
                for (int j = 0; j < 4; j++) {
                    final float br = this.bright[j];
                    AoMath.mulColor(a, at, j, br * tr, br * tg, br * tb);
                }
            } else {
                for (int j = 0; j < 4; j++) {
                    final float br = this.bright[j];
                    AoMath.mulColor(a, at, j, br, br, br);
                }
            }
            AoMath.shift(a, at, bx, by, bz);
            this.n = at + 28;
        }
        return true;
    }

    private boolean flat(
            Block block,
            BakedModel model,
            BlockPos pos,
            int x,
            int y,
            int z,
            int rx,
            int ry,
            int rz,
            boolean full) {
        double bx = x, by = y, bz = z;
        final Block.OffsetType ot = block.getOffsetType();
        if (ot != Block.OffsetType.NONE) {
            long l = x * 3129871 ^ z * 116129781L;
            l = l * l * 42317861L + l * 11L;
            bx += ((float) (l >> 16 & 15L) / 15.0F - 0.5) * 0.5;
            bz += ((float) (l >> 24 & 15L) / 15.0F - 0.5) * 0.5;
            if (ot == Block.OffsetType.XYZ) {
                by += ((float) (l >> 20 & 15L) / 15.0F - 1.0) * 0.2;
            }
        }
        bx -= this.ox;
        by -= this.oy;
        bz -= this.oz;
        for (int d = 0; d < 6; d++) {
            final List<BakedQuad> list = model.getQuads(DIRS[d]);
            if (!list.isEmpty()) {
                this.mq.set(x + AoMath.DX[d], y + AoMath.DY[d], z + AoMath.DZ[d]);
                if (block.shouldRenderFace(this.region, this.mq, DIRS[d])
                        && !this.flatQuads(
                                block,
                                pos,
                                list,
                                light(rx + AoMath.DX[d], ry + AoMath.DY[d], rz + AoMath.DZ[d]),
                                false,
                                rx,
                                ry,
                                rz,
                                full,
                                bx,
                                by,
                                bz)) {
                    return false;
                }
            }
        }
        final List<BakedQuad> general = model.getQuads();
        return general.isEmpty()
                || this.flatQuads(block, pos, general, -1, true, rx, ry, rz, full, bx, by, bz);
    }

    private boolean flatQuads(
            Block block,
            BlockPos pos,
            List<BakedQuad> list,
            int lightValue,
            boolean perQuad,
            int rx,
            int ry,
            int rz,
            boolean full,
            double bx,
            double by,
            double bz) {
        int i = lightValue;
        for (int e = 0, k = list.size(); e < k; e++) {
            final BakedQuad q = list.get(e);
            final int[] v = q.getVertices();
            if (v.length != 28) {
                return false;
            }
            if (perQuad) {
                final int face = q.getFace().getId();
                AoMath.faceShape(full, v, face, null, this.bits);
                i =
                        this.bits[0]
                                ? light(
                                        rx + AoMath.DX[face],
                                        ry + AoMath.DY[face],
                                        rz + AoMath.DZ[face])
                                : light(rx, ry, rz);
            }
            final int[] a = this.room();
            final int at = this.n;
            System.arraycopy(v, 0, a, at, 28);
            a[at + 6] = i;
            a[at + 13] = i;
            a[at + 20] = i;
            a[at + 27] = i;
            if (q.hasTint()) {
                int c = block.getColor(this.region, pos, q.getTintIndex());
                if (GameRenderer.anaglyphEnabled) {
                    c = TextureUtil.getAnaglyphColor(c);
                }
                final float g = (c >> 16 & 0xFF) / 255.0F,
                        h = (c >> 8 & 0xFF) / 255.0F,
                        b = (c & 0xFF) / 255.0F;
                for (int j = 0; j < 4; j++) {
                    AoMath.mulColor(a, at, j, g, h, b);
                }
            }
            AoMath.shift(a, at, bx, by, bz);
            this.n = at + 28;
        }
        return true;
    }

    private int rawLight(int x, int y, int z) {
        final int c = cell(x, y, z);
        if (rawGen[c] != gen) {
            this.mp.set(this.ox + x, this.oy + y, this.oz + z);
            raw[c] = this.region.getLightColor(this.mp, 0);
            rawGen[c] = gen;
        }
        return raw[c];
    }

    private int liquidLight(int x, int y, int z) {
        final int i = rawLight(x, y, z), j = rawLight(x, y + 1, z);
        final int k = i & 0xFF, l = j & 0xFF, m = i >> 16 & 0xFF, n = j >> 16 & 0xFF;
        return (k > l ? k : l) | (m > n ? m : n) << 16;
    }

    private float liquidHeight(int x, int y, int z, boolean water) {
        final int key = cell(x, y, z);
        final int mi = water ? 0 : 1;
        if (hGen[mi][key] == gen) {
            return hVal[mi][key];
        }
        final net.minecraft.block.material.Material m = water ? WATER : LAVA;
        int i = 0;
        float f = 0.0F;
        boolean full = false;
        for (int j = 0; j < 4; j++) {
            final int bx = x - (j & 1), bz = z - (j >> 1 & 1);
            if (mat[state(bx, y + 1, bz)] == m) {
                full = true;
                break;
            }
            final int c = state(bx, y, bz);
            final net.minecraft.block.material.Material m2 = mat[c];
            if (m2 == m) {
                final int k = lvl[c];
                if (k >= 8 || k == 0) {
                    f += LiquidBlock.getHeightLoss(k) * 10.0F;
                    i += 10;
                }
                f += LiquidBlock.getHeightLoss(k);
                i++;
            } else if (!m2.isSolid()) {
                f++;
                i++;
            }
        }
        final float h = full ? 1.0F : 1.0F - f / i;
        hVal[mi][key] = h;
        hGen[mi][key] = gen;
        return h;
    }

    private boolean liquidFace(
            int x, int y, int z, net.minecraft.block.material.Material self, boolean up) {
        final int c = state(x, y, z);
        return mat[c] != self && (up || (flag[c] & 1) == 0);
    }

    private void vt(double px, double py, double pz, int col, float u, float v, int lightInt) {
        final int[] a = this.out;
        final int at = this.n;
        a[at] = Float.floatToRawIntBits((float) (px - this.ox));
        a[at + 1] = Float.floatToRawIntBits((float) (py - this.oy));
        a[at + 2] = Float.floatToRawIntBits((float) (pz - this.oz));
        a[at + 3] = col;
        a[at + 4] = Float.floatToRawIntBits(u);
        a[at + 5] = Float.floatToRawIntBits(v);
        a[at + 6] = lightInt;
        this.n = at + 7;
    }

    private static int rgb(float r, float g, float b) {
        return (int) (r * 255.0F)
                | (int) (g * 255.0F) << 8
                | (int) (b * 255.0F) << 16
                | (int) (1.0F * 255.0F) << 24;
    }

    private final boolean[] bits4 = new boolean[4];

    private boolean gap(int x, int y, int z, net.minecraft.block.material.Material self) {
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                final int c = state(x + i, y, z + j);
                if (mat[c] != self && (flag[c] & 8) == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private void liquid(LiquidBlock block, BlockPos pos, int x, int y, int z) {
        this.n = 0;
        final int rx = x - this.ox, ry = y - this.oy, rz = z - this.oz;
        final net.minecraft.block.material.Material self = block.getMaterial();
        final boolean water = self == WATER;
        final TextureAtlasSprite[] sprites = water ? this.sprW : this.sprL;

        final boolean top = liquidFace(rx, ry + 1, rz, self, true);
        final boolean bottom = liquidFace(rx, ry - 1, rz, self, false);
        final boolean[] sides = this.bits4;
        sides[0] = liquidFace(rx, ry, rz - 1, self, false);
        sides[1] = liquidFace(rx, ry, rz + 1, self, false);
        sides[2] = liquidFace(rx - 1, ry, rz, self, false);
        sides[3] = liquidFace(rx + 1, ry, rz, self, false);
        if (!top && !bottom && !sides[0] && !sides[1] && !sides[2] && !sides[3]) {
            return;
        }
        if (this.n + 7 * 4 * 12 > this.out.length) {
            this.out = java.util.Arrays.copyOf(this.out, this.out.length * 2);
            this.buf = IntBuffer.wrap(this.out);
        }
        final int color = block.getColor(this.region, pos, 0);
        final float f = (color >> 16 & 0xFF) / 255.0F;
        final float g = (color >> 8 & 0xFF) / 255.0F;
        final float h = (color & 0xFF) / 255.0F;

        final float j = 0.5F, k = 1.0F, l = 0.8F, m = 0.6F;
        float n = liquidHeight(rx, ry, rz, water);
        float o = liquidHeight(rx, ry, rz + 1, water);
        float p = liquidHeight(rx + 1, ry, rz + 1, water);
        float q = liquidHeight(rx + 1, ry, rz, water);
        final double d = x, e = y, r = z;
        final float s = 0.001F;
        if (top) {
            final float t = (float) LiquidBlock.getFlowAngle(this.region, pos, self);
            final TextureAtlasSprite sprite = t > -999.0F ? sprites[1] : sprites[0];
            n -= s;
            o -= s;
            p -= s;
            q -= s;
            final float u, w, y1, aa, v, xx, z1, ab;
            if (t < -999.0F) {
                u = sprite.getU(0.0);
                v = sprite.getV(0.0);
                w = u;
                xx = sprite.getV(16.0);
                y1 = sprite.getU(16.0);
                z1 = xx;
                aa = y1;
                ab = v;
            } else {
                final float ac = MathHelper.sin(t) * 0.25F;
                final float ad = MathHelper.cos(t) * 0.25F;
                u = sprite.getU(8.0F + (-ad - ac) * 16.0F);
                v = sprite.getV(8.0F + (-ad + ac) * 16.0F);
                w = sprite.getU(8.0F + (-ad + ac) * 16.0F);
                xx = sprite.getV(8.0F + (ad + ac) * 16.0F);
                y1 = sprite.getU(8.0F + (ad + ac) * 16.0F);
                z1 = sprite.getV(8.0F + (ad - ac) * 16.0F);
                aa = sprite.getU(8.0F + (ad - ac) * 16.0F);
                ab = sprite.getV(8.0F + (-ad - ac) * 16.0F);
            }
            final int lt = liquidLight(rx, ry, rz);
            final int col = rgb(k * f, k * g, k * h);
            vt(d + 0.0, e + n, r + 0.0, col, u, v, lt);
            vt(d + 0.0, e + o, r + 1.0, col, w, xx, lt);
            vt(d + 1.0, e + p, r + 1.0, col, y1, z1, lt);
            vt(d + 1.0, e + q, r + 0.0, col, aa, ab, lt);
            if (gap(rx, ry + 1, rz, self)) {
                vt(d + 0.0, e + n, r + 0.0, col, u, v, lt);
                vt(d + 1.0, e + q, r + 0.0, col, aa, ab, lt);
                vt(d + 1.0, e + p, r + 1.0, col, y1, z1, lt);
                vt(d + 0.0, e + o, r + 1.0, col, w, xx, lt);
            }
        }

        if (bottom) {
            final float t = sprites[0].getUMin();
            final float u = sprites[0].getUMax();
            final float w = sprites[0].getVMin();
            final float y1 = sprites[0].getVMax();
            final int lt = liquidLight(rx, ry - 1, rz);
            final int col = rgb(j, j, j);
            vt(d, e, r + 1.0, col, t, y1, lt);
            vt(d, e, r, col, t, w, lt);
            vt(d + 1.0, e, r, col, u, w, lt);
            vt(d + 1.0, e, r + 1.0, col, u, y1, lt);
        }

        for (int ao = 0; ao < 4; ao++) {
            final int ap = ao == 2 ? -1 : ao == 3 ? 1 : 0;
            final int aq = ao == 0 ? -1 : ao == 1 ? 1 : 0;
            final TextureAtlasSprite sprite = sprites[1];
            if (sides[ao]) {
                final float aa, v;
                final double ar, at, as, au;
                if (ao == 0) {
                    aa = n;
                    v = q;
                    ar = d;
                    as = d + 1.0;
                    at = r + s;
                    au = r + s;
                } else if (ao == 1) {
                    aa = p;
                    v = o;
                    ar = d + 1.0;
                    as = d;
                    at = r + 1.0 - s;
                    au = r + 1.0 - s;
                } else if (ao == 2) {
                    aa = o;
                    v = n;
                    ar = d + s;
                    as = d + s;
                    at = r + 1.0;
                    au = r;
                } else {
                    aa = q;
                    v = p;
                    ar = d + 1.0 - s;
                    as = d + 1.0 - s;
                    at = r;
                    au = r + 1.0;
                }
                final float ak = sprite.getU(0.0);
                final float av = sprite.getU(8.0);
                final float aw = sprite.getV((1.0F - aa) * 16.0F * 0.5F);
                final float ax = sprite.getV((1.0F - v) * 16.0F * 0.5F);
                final float ay = sprite.getV(8.0);
                final int lt = liquidLight(rx + ap, ry, rz + aq);
                final float bc = ao < 2 ? l : m;
                final int col = rgb(k * bc * f, k * bc * g, k * bc * h);
                vt(ar, e + aa, at, col, ak, aw, lt);
                vt(as, e + v, au, col, av, ax, lt);
                vt(as, e + 0.0, au, col, av, ay, lt);
                vt(ar, e + 0.0, at, col, ak, ay, lt);
                vt(ar, e + 0.0, at, col, ak, ay, lt);
                vt(as, e + 0.0, au, col, av, ay, lt);
                vt(as, e + v, au, col, av, ax, lt);
                vt(ar, e + aa, at, col, ak, aw, lt);
            }
        }
    }
}
