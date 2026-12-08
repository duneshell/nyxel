package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Props;
import net.minecraft.client.render.entity.ArrowRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArrowRenderer.class, priority = 2000)
public abstract class ArrowRendererMixin extends EntityRenderer<ArrowEntity> {
    protected ArrowRendererMixin(EntityRenderDispatcher d) {
        super(d);
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/projectile/ArrowEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$arrow(
            ArrowEntity a, double d, double e, double f, float g, float h, CallbackInfo ci) {
        ci.cancel();
        this.bindTexture(a);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        GlStateManager.rotatef(a.prevYaw + (a.yaw - a.prevYaw) * h - 90.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(a.prevPitch + (a.pitch - a.prevPitch) * h, 0.0F, 0.0F, 1.0F);
        GlStateManager.enableRescaleNormal();
        final float s = a.shake - h;
        if (s > 0.0F) {
            GlStateManager.rotatef(-MathHelper.sin(s * 3.0F) * s, 0.0F, 0.0F, 1.0F);
        }
        if (!apex$legion() && !Props.replay(Props.key(1, 0))) {
            final Tessellator t = Tessellator.getInstance();
            final BufferBuilder b = t.getBuilder();
            final float r = 0.05625F, tu = 0.0F, tv = 0.15625F, p = 5 / 32.0F, q = 10 / 32.0F;
            GlStateManager.rotatef(45.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.scalef(r, r, r);
            GlStateManager.translatef(-4.0F, 0.0F, 0.0F);
            GL11.glNormal3f(r, 0.0F, 0.0F);
            b.begin(7, DefaultVertexFormat.POSITION_TEX);
            b.vertex(-7.0, -2.0, -2.0).texture(tu, p).nextVertex();
            b.vertex(-7.0, -2.0, 2.0).texture(tv, p).nextVertex();
            b.vertex(-7.0, 2.0, 2.0).texture(tv, q).nextVertex();
            b.vertex(-7.0, 2.0, -2.0).texture(tu, q).nextVertex();
            t.end();
            GL11.glNormal3f(-r, 0.0F, 0.0F);
            b.begin(7, DefaultVertexFormat.POSITION_TEX);
            b.vertex(-7.0, 2.0, -2.0).texture(tu, p).nextVertex();
            b.vertex(-7.0, 2.0, 2.0).texture(tv, p).nextVertex();
            b.vertex(-7.0, -2.0, 2.0).texture(tv, q).nextVertex();
            b.vertex(-7.0, -2.0, -2.0).texture(tu, q).nextVertex();
            t.end();
            for (int u = 0; u < 4; u++) {
                GlStateManager.rotatef(90.0F, 1.0F, 0.0F, 0.0F);
                GL11.glNormal3f(0.0F, 0.0F, r);
                b.begin(7, DefaultVertexFormat.POSITION_TEX);
                b.vertex(-8.0, -2.0, 0.0).texture(0.0F, 0.0F).nextVertex();
                b.vertex(8.0, -2.0, 0.0).texture(0.5F, 0.0F).nextVertex();
                b.vertex(8.0, 2.0, 0.0).texture(0.5F, p).nextVertex();
                b.vertex(-8.0, 2.0, 0.0).texture(0.0F, p).nextVertex();
                t.end();
            }
            Props.done();
        }
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.render(a, d, e, f, g, h);
    }

    private static int[] apex$mesh;

    private static boolean apex$legion() {
        if (!dev.apex.misc.Legion.on()) {
            return false;
        }
        if (apex$mesh == null) {
            final float p = 5 / 32.0F, q = 10 / 32.0F, tv = 0.15625F;
            final float[] a = {
                -7, -2, -2, 0, p, 1, 0, 0, -7, -2, 2, tv, p, 1, 0, 0, -7, 2, 2, tv, q, 1, 0, 0, -7,
                        2, -2, 0, q, 1, 0, 0,
                -7, 2, -2, 0, p, -1, 0, 0, -7, 2, 2, tv, p, -1, 0, 0, -7, -2, 2, tv, q, -1, 0, 0,
                        -7, -2, -2, 0, q, -1, 0, 0
            };
            final float[] o = java.util.Arrays.copyOf(a, 8 * 4 * 6);
            for (int u = 0; u < 4; u++) {
                final double r = Math.toRadians(90.0 * (u + 1));
                final float c = (float) Math.cos(r), s = (float) Math.sin(r);
                final float[] f = {
                    -8, -2, 0, 0, 0, 8, -2, 0, 0.5F, 0, 8, 2, 0, 0.5F, p, -8, 2, 0, 0, p
                };
                for (int v = 0; v < 4; v++) {
                    final int at = 64 + u * 32 + v * 8;
                    final float y = f[v * 5 + 1], z = f[v * 5 + 2];
                    o[at] = f[v * 5];
                    o[at + 1] = y * c - z * s;
                    o[at + 2] = y * s + z * c;
                    o[at + 3] = f[v * 5 + 3];
                    o[at + 4] = f[v * 5 + 4];
                    o[at + 5] = 0.0F;
                    o[at + 6] = -s;
                    o[at + 7] = c;
                }
            }
            apex$mesh = dev.apex.misc.Legion.quadMesh(o);
        }
        final float r = 0.05625F;
        GlStateManager.pushMatrix();
        GlStateManager.rotatef(45.0F, 1.0F, 0.0F, 0.0F);
        GlStateManager.scalef(r, r, r);
        GlStateManager.translatef(-4.0F, 0.0F, 0.0F);
        final boolean ok = dev.apex.misc.Legion.meshQueue(apex$mesh, -1);
        GlStateManager.popMatrix();
        return ok;
    }
}
