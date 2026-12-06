package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import dev.apex.misc.CloudLists;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class CloudMixin {
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private TextureManager textureManager;
    @Shadow
    private ClientWorld world;
    @Shadow
    private int ticks;
    @Shadow
    @Final
    private static Identifier CLOUDS_LOCATION;

    @Unique
    private static boolean apex$failed;

    @Inject(method = "renderClouds(FI)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$clouds(float f, int i, CallbackInfo ci) {
        if (!ApexConfig.cloudsRender) {
            ci.cancel();
            return;
        }
        if (this.minecraft.world.dimension.isOverworld() && dev.apex.misc.FrameHold.skipping(f, 1)) {
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            ci.cancel();
            return;
        }
        if (apex$failed || !this.minecraft.world.dimension.isOverworld()) {
            return;
        }
        try {
            final boolean fancy = this.minecraft.options.getCloudRenderMode() == 2;
            final Entity cam = this.minecraft.getCamera();
            final float g = (float) (cam.prevTickY + (cam.y - cam.prevTickY) * f);
            final double d = this.ticks + f;
            Vec3d vec3d = this.world.getCloudColor(f);
            float o = (float) vec3d.x, p = (float) vec3d.y, q = (float) vec3d.z;
            if (i != 2) {
                final float r = (o * 30.0F + p * 59.0F + q * 11.0F) / 100.0F;
                final float s = (o * 30.0F + p * 70.0F) / 100.0F;
                final float t = (o * 30.0F + q * 70.0F) / 100.0F;
                o = r;
                p = s;
                q = t;
            }
            if (fancy) {
                this.apex$fancy(f, i, cam, g, d, o, p, q);
            } else {
                this.apex$fast(f, cam, g, d, o, p, q);
            }
            ci.cancel();
        } catch (Throwable t) {
            apex$failed = true;
            Apex.LOG.warn("Cloud display lists switched off", t);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    @Unique
    private void apex$fast(float f, Entity cam, float g, double d, float h, float l, float m) {
        GlStateManager.disableCull();
        this.textureManager.bind(CLOUDS_LOCATION);
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        double e = cam.prevX + (cam.x - cam.prevX) * f + d * 0.03F;
        double q = cam.prevZ + (cam.z - cam.prevZ) * f;
        final int r = MathHelper.floor(e / 2048.0);
        final int s = MathHelper.floor(q / 2048.0);
        e -= r * 2048;
        q -= s * 2048;
        final float t = this.world.dimension.getCloudHeight() - g + 0.33F;
        final float u = (float) (e * 4.8828125E-4);
        final float v = (float) (q * 4.8828125E-4);
        CloudLists.fast(h, l, m);
        GL11.glMatrixMode(5890);
        GL11.glPushMatrix();
        GL11.glTranslatef(u, v, 0.0F);
        GL11.glMatrixMode(5888);
        GL11.glPushMatrix();
        GL11.glTranslatef(0.0F, t, 0.0F);
        CloudLists.callFast();
        GL11.glPopMatrix();
        GL11.glMatrixMode(5890);
        GL11.glPopMatrix();
        GL11.glMatrixMode(5888);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
    }

    @Unique
    private void apex$fancy(float f, int i, Entity cam, float g, double d, float o, float p, float q) {
        GlStateManager.disableCull();
        double e = (cam.prevX + (cam.x - cam.prevX) * f + d * 0.03F) / 12.0;
        double k = (cam.prevZ + (cam.z - cam.prevZ) * f) / 12.0 + 0.33F;
        final float l = this.world.dimension.getCloudHeight() - g + 0.33F;
        final int m = MathHelper.floor(e / 2048.0);
        final int n = MathHelper.floor(k / 2048.0);
        e -= m * 2048;
        k -= n * 2048;
        this.textureManager.bind(CLOUDS_LOCATION);
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        final float ab = MathHelper.floor(e) * 0.00390625F;
        final float ac = MathHelper.floor(k) * 0.00390625F;
        final float ad = (float) (e - MathHelper.floor(e));
        final float ae = (float) (k - MathHelper.floor(k));
        CloudLists.fancy(o, p, q);
        GlStateManager.scalef(12.0F, 1.0F, 12.0F);

        GL11.glMatrixMode(5890);
        GL11.glPushMatrix();
        GL11.glTranslatef(ab, ac, 0.0F);
        GL11.glMatrixMode(5888);
        GL11.glPushMatrix();
        GL11.glTranslatef(-ad, l, -ae);
        final boolean bottom = l > -5.0F, top = l <= 5.0F;
        for (int ai = 0; ai < 2; ai++) {
            if (ai == 0) {
                GlStateManager.colorMask(false, false, false, false);
            } else {
                switch (i) {
                    case 0:
                        GlStateManager.colorMask(false, true, true, true);
                        break;
                    case 1:
                        GlStateManager.colorMask(true, false, false, true);
                        break;
                    default:
                        GlStateManager.colorMask(true, true, true, true);
                }
            }
            CloudLists.callFancy(bottom, top);
        }
        GL11.glPopMatrix();
        GL11.glMatrixMode(5890);
        GL11.glPopMatrix();
        GL11.glMatrixMode(5888);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
    }
}
