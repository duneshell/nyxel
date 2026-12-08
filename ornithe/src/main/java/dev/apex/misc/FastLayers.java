package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.model.ModelBatch;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;

public final class FastLayers {
    private FastLayers() {}

    public static void cape(PlayerRenderer parent, ClientPlayerEntity p, float h) {
        if (!p.hasInfo()
                || p.isInvisible()
                || !p.isModelPartVisible(PlayerModelPart.CAPE)
                || p.getCapeTextureLocation() == null) {
            return;
        }
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        parent.bindTexture(p.getCapeTextureLocation());
        final double dx =
                p.lastCapeX + (p.capeX - p.lastCapeX) * h - (p.prevX + (p.x - p.prevX) * h);
        final double dy =
                p.lastCapeY + (p.capeY - p.lastCapeY) * h - (p.prevY + (p.y - p.prevY) * h);
        final double dz =
                p.lastCapeZ + (p.capeZ - p.lastCapeZ) * h - (p.prevZ + (p.z - p.prevZ) * h);
        final float yaw =
                (p.prevBodyYaw + (p.bodyYaw - p.prevBodyYaw) * h) * (float) Math.PI / 180.0F;
        final double sin = MathHelper.sin(yaw);
        final double cos = -MathHelper.cos(yaw);
        float lift = MathHelper.clamp((float) dy * 10.0F, -6.0F, 32.0F);
        float back = (float) (dx * sin + dz * cos) * 100.0F;
        final float side = (float) (dx * cos - dz * sin) * 100.0F;
        if (back < 0.0F) {
            back = 0.0F;
        }
        final float stride = p.prevStrideDistance + (p.strideDistance - p.prevStrideDistance) * h;
        lift +=
                MathHelper.sin(
                                (p.prevHorizontalSpeed
                                                + (p.horizontalVelocity - p.prevHorizontalSpeed)
                                                        * h)
                                        * 6.0F)
                        * 32.0F
                        * stride;
        if (p.isSneaking()) {
            lift += 25.0F;
        }
        ModelBatch.begin();
        try {
            GlStateManager.pushMatrix();
            GlStateManager.translatef(0.0F, 0.0F, 0.125F);
            GlStateManager.rotatef(6.0F + back / 2.0F + lift, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotatef(side / 2.0F, 0.0F, 0.0F, 1.0F);
            GlStateManager.rotatef(-side / 2.0F, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotatef(180.0F, 0.0F, 1.0F, 0.0F);
            parent.getModel().renderCape(0.0625F);
            GlStateManager.popMatrix();
        } finally {
            ModelBatch.end();
        }
    }

    public static boolean far(net.minecraft.entity.Entity e, double r2) {
        final net.minecraft.entity.Entity c =
                net.minecraft.client.Minecraft.getInstance().getCamera();
        if (c == null || c == e) {
            return false;
        }
        final double dx = e.x - c.x, dy = e.y - c.y, dz = e.z - c.z;
        return dx * dx + dy * dy + dz * dz > r2;
    }

    public static boolean headNeeded(LivingEntity e) {
        final ItemStack s = e.getArmor(3);
        if (s == null) {
            return false;
        }
        final Item i = s.getItem();
        return i instanceof BlockItem || i == Items.SKULL;
    }

    private static boolean ownRecording;

    public static boolean heldBegin(LivingEntity e, ItemStack s, ModelTransformations.Type type) {
        ownRecording = false;
        heldAttach = false;
        if (Tableau.capturing) {
            if (type == ModelTransformations.Type.THIRD_PERSON && Legion.attach == 0) {
                Legion.attach = 2;
                heldAttach = true;
            }
            return false;
        }
        if (e == null
                || s == null
                || StillCache.isOpen()
                || (type != ModelTransformations.Type.THIRD_PERSON
                        && type != ModelTransformations.Type.HEAD)) {
            return false;
        }
        final Item item = s.getItem();
        if (item == null
                || item == Items.SKULL
                || item == Items.BANNER
                || item == Items.FISHING_ROD
                || item == Items.BOW
                || s.hasEnchantmentGlint()) {
            return false;
        }
        if (e instanceof PlayerEntity
                && (((PlayerEntity) e).isUsingItem() || ((PlayerEntity) e).fishingBobber != null)) {
            return false;
        }
        long key = 1L << 62;
        key |= (long) Item.getId(item) << 40;
        key |= (long) (s.getMetadata() & 0xFFFF) << 24;
        key ^= (long) item.getDisplayColor(s, 0) * 0x9E3779B97F4A7C15L;
        key = key * 31 + type.ordinal();
        key = key * 31 + (e instanceof LocalClientPlayerEntity ? 1 : 0);
        net.minecraft.client.Minecraft.getInstance()
                .getTextureManager()
                .bind(net.minecraft.client.render.texture.TextureAtlas.BLOCKS_LOCATION);
        if (StillCache.shape(key, true)) {
            return true;
        }
        ownRecording = StillCache.isOpen();
        return false;
    }

    private static boolean heldAttach;

    public static void heldEnd() {
        StillCache.judge();
        if (heldAttach) {
            heldAttach = false;
            Legion.attach = 0;
        }
        if (ownRecording) {
            ownRecording = false;
            StillCache.end();
        }
    }
}
