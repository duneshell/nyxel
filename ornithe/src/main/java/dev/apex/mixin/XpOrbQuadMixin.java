package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.Legion;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.ExperienceOrbRenderer;
import net.minecraft.entity.XpOrbEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ExperienceOrbRenderer.class)
public abstract class XpOrbQuadMixin extends EntityRenderer<XpOrbEntity> {
    private static final int[][] apex$meshes = new int[16][];

    protected XpOrbQuadMixin(EntityRenderDispatcher dispatcher) {
        super(dispatcher);
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/XpOrbEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$legion(
            XpOrbEntity x, double d, double e, double f, float g, float h, CallbackInfo ci) {
        if (!Legion.on()) {
            return;
        }
        final int size = x.getSize();
        if (size < 0 || size > 15) {
            return;
        }
        int[] mesh = apex$meshes[size];
        if (mesh == null) {
            final float j = (size % 4 * 16) / 64.0F,
                    k = (size % 4 * 16 + 16) / 64.0F,
                    l = (size / 4 * 16) / 64.0F,
                    m = (size / 4 * 16 + 16) / 64.0F;
            final float[] p = {
                -0.5F, -0.25F, 0, j, m, 0, 1, 0,
                0.5F, -0.25F, 0, k, m, 0, 1, 0,
                0.5F, 0.75F, 0, k, l, 0, 1, 0,
                -0.5F, 0.75F, 0, j, l, 0, 1, 0
            };
            mesh = Legion.quadMesh(p);
            apex$meshes[size] = mesh;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        this.bindTexture(x);
        final int q = x.getLightLevel(h);
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, (q % 65536) / 1.0F, (q / 65536) / 1.0F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        final float u = (x.renderTicks + h) / 2.0F;
        final int s = (int) ((MathHelper.sin(u + 0.0F) + 1.0F) * 0.5F * 255.0F);
        final int w =
                (int) ((MathHelper.sin(u + (float) (Math.PI * 4.0 / 3.0)) + 1.0F) * 0.1F * 255.0F);
        GlStateManager.rotatef(180.0F - this.dispatcher.cameraYaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(-this.dispatcher.cameraPitch, 1.0F, 0.0F, 0.0F);
        GlStateManager.scalef(0.3F, 0.3F, 0.3F);
        final boolean ok = Legion.meshQueue(mesh, (128 << 24) | (s << 16) | (255 << 8) | w);
        GlStateManager.popMatrix();
        if (ok) {
            super.render(x, d, e, f, g, h);
            ci.cancel();
        }
    }
}
