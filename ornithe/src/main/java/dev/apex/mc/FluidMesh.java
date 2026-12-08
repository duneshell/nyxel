package dev.apex.mc;

import dev.apex.misc.Reload;
import net.minecraft.block.Block;
import net.minecraft.block.LiquidBlock;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldView;

final class FluidMesh {
    static final int VERT = 7, MAX_QUADS = 11;

    private static volatile int spriteGen = -1;
    private static TextureAtlasSprite[] lava, water;

    private final BlockPos.Mutable p = new BlockPos.Mutable(0, 0, 0);
    final int[] out = new int[MAX_QUADS * 4 * VERT];
    int vertices;
    private double offX, offY, offZ;
    private final boolean[] side = new boolean[4];

    static void sprites() {
        final int g = Reload.gen;
        if (spriteGen == g && water != null) {
            return;
        }
        final TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
        final TextureAtlasSprite[] l = new TextureAtlasSprite[2], w = new TextureAtlasSprite[2];
        l[0] = atlas.getSprite("minecraft:blocks/lava_still");
        l[1] = atlas.getSprite("minecraft:blocks/lava_flow");
        w[0] = atlas.getSprite("minecraft:blocks/water_still");
        w[1] = atlas.getSprite("minecraft:blocks/water_flow");
        lava = l;
        water = w;
        spriteGen = g;
        dev.apex.terrain.AnimVis.sprites(w[0], w[1], l[0], l[1]);
    }

    static boolean eligible(Block b) {
        return b instanceof LiquidBlock && b.getClass().getName().startsWith("net.minecraft.");
    }

    private void vertex(
            double x,
            double y,
            double z,
            float r,
            float g,
            float b,
            float u,
            float v,
            int ag,
            int ah) {
        final int o = vertices * VERT;
        final int[] a = out;
        a[o] = Float.floatToRawIntBits((float) (x + offX));
        a[o + 1] = Float.floatToRawIntBits((float) (y + offY));
        a[o + 2] = Float.floatToRawIntBits((float) (z + offZ));
        a[o + 3] =
                255 << 24
                        | ((int) (b * 255.0F) & 255) << 16
                        | ((int) (g * 255.0F) & 255) << 8
                        | (int) (r * 255.0F) & 255;
        a[o + 4] = Float.floatToRawIntBits(u);
        a[o + 5] = Float.floatToRawIntBits(v);
        a[o + 6] = (ag & 0xFFFF) << 16 | ah & 0xFFFF;
        vertices++;
    }

    private int light(WorldView w, int x, int y, int z) {
        final int i = w.getLightColor(p.set(x, y, z), 0);
        final int j = w.getLightColor(p.set(x, y + 1, z), 0);
        final int k = i & 0xFF, l = j & 0xFF, m = i >> 16 & 0xFF, n = j >> 16 & 0xFF;
        return (k > l ? k : l) | (m > n ? m : n) << 16;
    }

    private float height(WorldView w, int x, int y, int z, Material mat) {
        int count = 0;
        float sum = 0.0F;
        for (int j = 0; j < 4; j++) {
            final int bx = x - (j & 1), bz = z - (j >> 1 & 1);
            if (w.getBlockState(p.set(bx, y + 1, bz)).getBlock().getMaterial() == mat) {
                return 1.0F;
            }
            final BlockState st = w.getBlockState(p.set(bx, y, bz));
            final Material m2 = st.getBlock().getMaterial();
            if (m2 == mat) {
                final int level = st.get(LiquidBlock.LEVEL);
                if (level >= 8 || level == 0) {
                    sum += LiquidBlock.getHeightLoss(level) * 10.0F;
                    count += 10;
                }
                sum += LiquidBlock.getHeightLoss(level);
                count++;
            } else if (!m2.isSolid()) {
                sum++;
                count++;
            }
        }
        return 1.0F - sum / count;
    }

    boolean mesh(WorldView world, LiquidBlock block, int x, int y, int z, int ox, int oy, int oz) {
        vertices = 0;
        sprites();
        block.updateShape(world, p.set(x, y, z));
        final Material mat = block.getMaterial();
        final TextureAtlasSprite[] spr = mat == Material.LAVA ? lava : water;
        final int tint = block.getColor(world, p.set(x, y, z));
        final float cr = (tint >> 16 & 0xFF) / 255.0F,
                cg = (tint >> 8 & 0xFF) / 255.0F,
                cb = (tint & 0xFF) / 255.0F;
        final boolean up = block.shouldRenderFace(world, p.set(x, y + 1, z), Direction.UP);
        final boolean down = block.shouldRenderFace(world, p.set(x, y - 1, z), Direction.DOWN);
        side[0] = block.shouldRenderFace(world, p.set(x, y, z - 1), Direction.NORTH);
        side[1] = block.shouldRenderFace(world, p.set(x, y, z + 1), Direction.SOUTH);
        side[2] = block.shouldRenderFace(world, p.set(x - 1, y, z), Direction.WEST);
        side[3] = block.shouldRenderFace(world, p.set(x + 1, y, z), Direction.EAST);
        if (!up && !down && !side[0] && !side[1] && !side[2] && !side[3]) {
            return false;
        }
        offX = ox;
        offY = oy;
        offZ = oz;
        final float k = 1.0F, k8 = 0.8F, k6 = 0.6F, half = 0.5F;
        final float hNW = height(world, x, y, z, mat);
        final float hSW = height(world, x, y, z + 1, mat);
        final float hSE = height(world, x + 1, y, z + 1, mat);
        final float hNE = height(world, x + 1, y, z, mat);
        float n = hNW, o = hSW, pp = hSE, q = hNE;
        final double d = x, e = y, r = z;
        final float s = 0.001F;
        if (up) {
            TextureAtlasSprite sp = spr[0];
            final float angle = (float) LiquidBlock.getFlowAngle(world, p.set(x, y, z), mat);
            if (angle > -999.0F) {
                sp = spr[1];
            }
            n -= s;
            o -= s;
            pp -= s;
            q -= s;
            final float u0, v0, u1, v1, u2, v2, u3, v3;
            if (angle < -999.0F) {
                u0 = sp.getU(0.0);
                v0 = sp.getV(0.0);
                u1 = u0;
                v1 = sp.getV(16.0);
                u2 = sp.getU(16.0);
                v2 = v1;
                u3 = u2;
                v3 = v0;
            } else {
                final float sn = MathHelper.sin(angle) * 0.25F, cs = MathHelper.cos(angle) * 0.25F;
                u0 = sp.getU(8.0F + (-cs - sn) * 16.0F);
                v0 = sp.getV(8.0F + (-cs + sn) * 16.0F);
                u1 = sp.getU(8.0F + (-cs + sn) * 16.0F);
                v1 = sp.getV(8.0F + (cs + sn) * 16.0F);
                u2 = sp.getU(8.0F + (cs + sn) * 16.0F);
                v2 = sp.getV(8.0F + (cs - sn) * 16.0F);
                u3 = sp.getU(8.0F + (cs - sn) * 16.0F);
                v3 = sp.getV(8.0F + (-cs - sn) * 16.0F);
            }
            final int lc = light(world, x, y, z);
            final int ag = lc >> 16 & 65535, ah = lc & 65535;
            final float ar = k * cr, ag2 = k * cg, ab = k * cb;
            vertex(d + 0.0, e + n, r + 0.0, ar, ag2, ab, u0, v0, ag, ah);
            vertex(d + 0.0, e + o, r + 1.0, ar, ag2, ab, u1, v1, ag, ah);
            vertex(d + 1.0, e + pp, r + 1.0, ar, ag2, ab, u2, v2, ag, ah);
            vertex(d + 1.0, e + q, r + 0.0, ar, ag2, ab, u3, v3, ag, ah);
            if (block.isNeighboringGap(world, p.set(x, y + 1, z))) {
                vertex(d + 0.0, e + n, r + 0.0, ar, ag2, ab, u0, v0, ag, ah);
                vertex(d + 1.0, e + q, r + 0.0, ar, ag2, ab, u3, v3, ag, ah);
                vertex(d + 1.0, e + pp, r + 1.0, ar, ag2, ab, u2, v2, ag, ah);
                vertex(d + 0.0, e + o, r + 1.0, ar, ag2, ab, u1, v1, ag, ah);
            }
        }
        if (down) {
            final float t = spr[0].getUMin(),
                    u = spr[0].getUMax(),
                    w = spr[0].getVMin(),
                    yy = spr[0].getVMax();
            final int lb = light(world, x, y - 1, z);
            final int ag = lb >> 16 & 65535, ah = lb & 65535;
            vertex(d, e, r + 1.0, half, half, half, t, yy, ag, ah);
            vertex(d, e, r, half, half, half, t, w, ag, ah);
            vertex(d + 1.0, e, r, half, half, half, u, w, ag, ah);
            vertex(d + 1.0, e, r + 1.0, half, half, half, u, yy, ag, ah);
        }
        for (int dir = 0; dir < 4; dir++) {
            if (!side[dir]) {
                continue;
            }
            final int dx = dir == 2 ? -1 : dir == 3 ? 1 : 0, dz = dir == 0 ? -1 : dir == 1 ? 1 : 0;
            final float ha, hb;
            final double x0, x1, z0, z1;
            if (dir == 0) {
                ha = n;
                hb = q;
                x0 = d;
                x1 = d + 1.0;
                z0 = r + s;
                z1 = r + s;
            } else if (dir == 1) {
                ha = pp;
                hb = o;
                x0 = d + 1.0;
                x1 = d;
                z0 = r + 1.0 - s;
                z1 = r + 1.0 - s;
            } else if (dir == 2) {
                ha = o;
                hb = n;
                x0 = d + s;
                x1 = d + s;
                z0 = r + 1.0;
                z1 = r;
            } else {
                ha = q;
                hb = pp;
                x0 = d + 1.0 - s;
                x1 = d + 1.0 - s;
                z0 = r;
                z1 = r + 1.0;
            }
            final TextureAtlasSprite sp = spr[1];
            final float u0 = sp.getU(0.0), u1 = sp.getU(8.0);
            final float va = sp.getV((1.0F - ha) * 16.0F * 0.5F),
                    vb = sp.getV((1.0F - hb) * 16.0F * 0.5F),
                    vc = sp.getV(8.0);
            final int lc = light(world, x + dx, y, z + dz);
            final int ag = lc >> 16 & 65535, ah = lc & 65535;
            final float shade = dir < 2 ? k8 : k6;
            final float cr2 = k * shade * cr, cg2 = k * shade * cg, cb2 = k * shade * cb;
            vertex(x0, e + ha, z0, cr2, cg2, cb2, u0, va, ag, ah);
            vertex(x1, e + hb, z1, cr2, cg2, cb2, u1, vb, ag, ah);
            vertex(x1, e + 0.0, z1, cr2, cg2, cb2, u1, vc, ag, ah);
            vertex(x0, e + 0.0, z0, cr2, cg2, cb2, u0, vc, ag, ah);
            vertex(x0, e + 0.0, z0, cr2, cg2, cb2, u0, vc, ag, ah);
            vertex(x1, e + 0.0, z1, cr2, cg2, cb2, u1, vc, ag, ah);
            vertex(x1, e + hb, z1, cr2, cg2, cb2, u1, vb, ag, ah);
            vertex(x0, e + ha, z0, cr2, cg2, cb2, u0, va, ag, ah);
        }
        return vertices > 0;
    }
}
