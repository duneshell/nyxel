package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.Legion;
import net.minecraft.client.render.entity.ArrowRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ArrowRenderer.class)
public abstract class ArrowQuadMixin extends EntityRenderer<ArrowEntity> {
    private static int[] apex$mesh;

    protected ArrowQuadMixin(EntityRenderDispatcher dispatcher) {
        super(dispatcher);
    }

    private static void apex$quad(
            float[] p, int q, float[][] v, float nx, float ny, float nz, int turns) {
        for (int t = 0; t < turns; t++) {
            for (int j = 0; j < 4; j++) {
                final float y = v[j][1];
                v[j][1] = -v[j][2];
                v[j][2] = y;
            }
            final float y = ny;
            ny = -nz;
            nz = y;
        }
        for (int j = 0; j < 4; j++) {
            final int w = q * 32 + j * 8;
            p[w] = v[j][0] - 4.0F;
            p[w + 1] = v[j][1];
            p[w + 2] = v[j][2];
            p[w + 3] = v[j][3];
            p[w + 4] = v[j][4];
            p[w + 5] = nx;
            p[w + 6] = ny;
            p[w + 7] = nz;
        }
    }

    private static int[] apex$mesh() {
        if (apex$mesh == null) {
            final float n = 0.0F, o = 0.15625F, pp = 5.0F / 32.0F, qq = 10.0F / 32.0F, k = 0.5F;
            final float[] p = new float[6 * 32];
            apex$quad(
                    p,
                    0,
                    new float[][] {
                        {-7, -2, -2, n, pp},
                        {-7, -2, 2, o, pp},
                        {-7, 2, 2, o, qq},
                        {-7, 2, -2, n, qq}
                    },
                    1,
                    0,
                    0,
                    0);
            apex$quad(
                    p,
                    1,
                    new float[][] {
                        {-7, 2, -2, n, pp},
                        {-7, 2, 2, o, pp},
                        {-7, -2, 2, o, qq},
                        {-7, -2, -2, n, qq}
                    },
                    -1,
                    0,
                    0,
                    0);
            for (int u = 0; u < 4; u++) {
                apex$quad(
                        p,
                        2 + u,
                        new float[][] {
                            {-8, -2, 0, 0, 0}, {8, -2, 0, k, 0}, {8, 2, 0, k, pp}, {-8, 2, 0, 0, pp}
                        },
                        0,
                        0,
                        1,
                        u + 1);
            }
            apex$mesh = Legion.quadMesh(p);
        }
        return apex$mesh;
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/projectile/ArrowEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$legion(
            ArrowEntity a, double d, double e, double f, float g, float h, CallbackInfo ci) {
        if (!Legion.on()) {
            return;
        }
        this.bindTexture(a);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        GlStateManager.rotatef(a.prevYaw + (a.yaw - a.prevYaw) * h - 90.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(a.prevPitch + (a.pitch - a.prevPitch) * h, 0.0F, 0.0F, 1.0F);
        final float s = a.shake - h;
        if (s > 0.0F) {
            GlStateManager.rotatef(-MathHelper.sin(s * 3.0F) * s, 0.0F, 0.0F, 1.0F);
        }
        GlStateManager.rotatef(45.0F, 1.0F, 0.0F, 0.0F);
        GlStateManager.scalef(0.05625F, 0.05625F, 0.05625F);
        final boolean ok = Legion.meshQueue(apex$mesh(), -1);
        GlStateManager.popMatrix();
        if (ok) {
            super.render(a, d, e, f, g, h);
            ci.cancel();
        }
    }
}
