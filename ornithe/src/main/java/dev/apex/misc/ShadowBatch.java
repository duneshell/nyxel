package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.ApexConfig;
import net.minecraft.block.Block;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

public final class ShadowBatch {
    private ShadowBatch() {}

    private static final Identifier SHADOW = new Identifier("textures/misc/shadow.png");
    private static boolean open;
    private static float[] v = new float[6 * 4 * 64];
    private static int n;
    private static boolean alphaTest;

    public static void begin() {
        open = ApexConfig.shadowBatch;
        n = 0;
    }

    public static boolean add(
            EntityRenderDispatcher dispatcher,
            Entity entity,
            float shadowSize,
            double d,
            double e,
            double f,
            float g,
            float h) {
        if (!open || StillCache.isOpen() || Tableau.capturing) {
            return false;
        }
        final World world = dispatcher.world;
        if (world == null) {
            return false;
        }
        float i = shadowSize;
        if (entity instanceof MobEntity) {
            final MobEntity mob = (MobEntity) entity;
            i *= mob.getShadowScale();
            if (mob.isBaby()) {
                i *= 0.5F;
            }
        }
        final double j = entity.prevTickX + (entity.x - entity.prevTickX) * h;
        final double k = entity.prevTickY + (entity.y - entity.prevTickY) * h;
        final double l = entity.prevTickZ + (entity.z - entity.prevTickZ) * h;
        final int m = MathHelper.floor(j - i),
                nn = MathHelper.floor(j + i),
                o = MathHelper.floor(k - i),
                p = MathHelper.floor(k);
        final int q = MathHelper.floor(l - i), r = MathHelper.floor(l + i);
        final double s = d - j, t = e - k, u = f - l;
        if (n == 0) {
            alphaTest = LegionState.alpha;
        }
        for (BlockPos pos :
                BlockPos.iterateRegionMutable(new BlockPos(m, o, q), new BlockPos(nn, p, r))) {
            final Block block = world.getBlockState(pos.down()).getBlock();
            if (block.getRenderType() != -1 && world.getRawBrightness(pos) > 3) {
                onBlock(world, block, d, e, f, pos, g, i, s, t, u);
            }
        }
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        return true;
    }

    private static void onBlock(
            World world,
            Block block,
            double d,
            double e,
            double f,
            BlockPos pos,
            float g,
            float h,
            double i,
            double j,
            double k) {
        if (!block.isFullCube()) {
            return;
        }
        double a = (g - (e - (pos.getY() + j)) / 2.0) * 0.5 * world.getBrightness(pos);
        if (a < 0.0) {
            return;
        }
        if (a > 1.0) {
            a = 1.0;
        }
        final double x0 = pos.getX() + block.getMinX() + i, x1 = pos.getX() + block.getMaxX() + i;
        final double y = pos.getY() + block.getMinY() + j + 0.015625;
        final double z0 = pos.getZ() + block.getMinZ() + k, z1 = pos.getZ() + block.getMaxZ() + k;
        final float u0 = (float) ((d - x0) / 2.0 / h + 0.5),
                u1 = (float) ((d - x1) / 2.0 / h + 0.5);
        final float w0 = (float) ((f - z0) / 2.0 / h + 0.5),
                w1 = (float) ((f - z1) / 2.0 / h + 0.5);
        final float al = (int) ((float) a * 255.0F);
        put(x0, y, z0, u0, w0, al);
        put(x0, y, z1, u0, w1, al);
        put(x1, y, z1, u1, w1, al);
        put(x1, y, z0, u1, w0, al);
    }

    private static void put(double x, double y, double z, float u, float w, float a) {
        if ((n + 1) * 6 > v.length) {
            v = java.util.Arrays.copyOf(v, v.length * 2);
        }
        final int o = n * 6;
        v[o] = (float) x;
        v[o + 1] = (float) y;
        v[o + 2] = (float) z;
        v[o + 3] = u;
        v[o + 4] = w;
        v[o + 5] = a;
        n++;
    }

    public static void end() {
        open = false;
        if (n == 0) {
            return;
        }
        final int count = n;
        n = 0;
        try {
            final boolean wasAlpha = LegionState.alpha;
            if (alphaTest) {
                GlStateManager.enableAlphaTest();
            } else {
                GlStateManager.disableAlphaTest();
            }
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(770, 771);
            net.minecraft.client.Minecraft.getInstance().getTextureManager().bind(SHADOW);
            GlStateManager.depthMask(false);
            final Tessellator tess = Tessellator.getInstance();
            final BufferBuilder b = tess.getBuilder();
            b.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < count; i++) {
                final int o = i * 6;
                b.vertex(v[o], v[o + 1], v[o + 2])
                        .texture(v[o + 3], v[o + 4])
                        .color(255, 255, 255, (int) v[o + 5])
                        .nextVertex();
            }
            tess.end();
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            if (wasAlpha) {
                GlStateManager.enableAlphaTest();
            } else {
                GlStateManager.disableAlphaTest();
            }
        } catch (Throwable t) {
            dev.apex.Apex.LOG.warn("shadow batch failed and is switched off ({})", t.toString());
            ApexConfig.shadowBatch = false;
        }
    }
}
