package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.NameTags;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Shadow @Final protected EntityRenderDispatcher dispatcher;

    @Inject(
            method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$label(
            Entity entity,
            String text,
            double x,
            double y,
            double z,
            int maxDistance,
            CallbackInfo ci) {
        final EntityRenderDispatcher d = this.dispatcher;
        final Entity viewer = d.camera;
        if (viewer == null || text == null) {
            return;
        }
        ci.cancel();
        if (entity.getSquaredDistanceTo(viewer) > (double) (maxDistance * maxDistance)) {
            return;
        }
        final TextRenderer font = d.getTextRenderer();
        final float scale = 0.016666668F * 1.6F;

        final int yOff = "deadmau5".equals(text) ? -10 : 0;
        final int half = NameTags.width(font, text) / 2;

        if ((dev.apex.font.GlyphCache.cacheable(text) || (dev.apex.font.GlyphCache.lineable(text)))
                && dev.apex.misc.LabelBatch.addLabel(
                        (float) x,
                        (float) y + entity.height + 0.5F,
                        (float) z,
                        d.cameraYaw,
                        d.cameraPitch,
                        scale,
                        half,
                        yOff)) {
            dev.apex.misc.LabelBatch.labelText(font, text, half, yOff);
            return;
        }

        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) x, (float) y + entity.height + 0.5F, (float) z);
        GL11.glNormal3f(0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(-d.cameraYaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(d.cameraPitch, 1.0F, 0.0F, 0.0F);
        GlStateManager.scalef(-scale, -scale, scale);
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        GlStateManager.disableDepthTest();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);

        GlStateManager.disableTexture();
        GlStateManager.color4f(0.0F, 0.0F, 0.0F, 0.25F);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(-half - 1, -1 + yOff);
        GL11.glVertex2f(-half - 1, 8 + yOff);
        GL11.glVertex2f(half + 1, 8 + yOff);
        GL11.glVertex2f(half + 1, -1 + yOff);
        GL11.glEnd();
        GlStateManager.enableTexture();

        font.draw(text, -half, yOff, 553648127);
        GlStateManager.enableDepthTest();
        GlStateManager.depthMask(true);
        font.draw(text, -half, yOff, -1);
        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();
    }
}
