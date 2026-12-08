package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.PlayerLod;
import dev.apex.misc.Props;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.PaintingRenderer;
import net.minecraft.entity.decoration.PaintingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PaintingRenderer.class, priority = 2000)
public abstract class PaintingRendererMixin extends EntityRenderer<PaintingEntity> {
    private static final java.util.WeakHashMap<PaintingEntity, int[]> LIGHT =
            new java.util.WeakHashMap<>();

    protected PaintingRendererMixin(EntityRenderDispatcher d) {
        super(d);
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/decoration/PaintingEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$painting(
            PaintingEntity p, double d, double e, double f, float g, float h, CallbackInfo ci) {
        if (dev.apex.misc.Decor.painting(p)) {
            ci.cancel();
            super.render(p, d, e, f, g, h);
            return;
        }
        if (this.dispatcher.world == null) {
            return;
        }
        final int light = this.uniformLight(p);
        if (light < 0) {
            return;
        }
        ci.cancel();
        GlStateManager.pushMatrix();
        GlStateManager.translated(d, e, f);
        GlStateManager.rotatef(180.0F - g, 0.0F, 1.0F, 0.0F);
        GlStateManager.enableRescaleNormal();
        this.bindTexture(p);
        final PaintingEntity.Motive m = p.motive;
        GlStateManager.scalef(0.0625F, 0.0625F, 0.0625F);
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, light % 65536, light / 65536);
        GlStateManager.color3f(1.0F, 1.0F, 1.0F);
        final long key =
                Props.key(
                        5,
                        (long) m.width << 40
                                | (long) m.height << 32
                                | (long) m.widthOffset << 16
                                | m.heightOffset);
        if (!Props.replay(key)) {
            draw(m.width, m.height, m.widthOffset, m.heightOffset);
            Props.done();
        }
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.render(p, d, e, f, g, h);
    }

    private static void draw(int w, int h, int k, int l) {
        final float f = -w / 2.0F,
                g = -h / 2.0F,
                hh = 0.5F,
                m = 0.75F,
                n = 0.8125F,
                o = 0.0F,
                p = 0.0625F,
                q = 0.75F,
                r = 0.8125F,
                s = 0.001953125F,
                t = 0.001953125F,
                u = 0.7519531F,
                v = 0.7519531F,
                wv = 0.0F,
                x = 0.0625F;
        final Tessellator tess = Tessellator.getInstance();
        final BufferBuilder b = tess.getBuilder();
        for (int y = 0; y < w / 16; y++) {
            for (int z = 0; z < h / 16; z++) {
                final float aa = f + (y + 1) * 16,
                        ab = f + y * 16,
                        ac = g + (z + 1) * 16,
                        ad = g + z * 16;
                final float ae = (k + w - y * 16) / 256.0F, af = (k + w - (y + 1) * 16) / 256.0F;
                final float ag = (l + h - z * 16) / 256.0F, ah = (l + h - (z + 1) * 16) / 256.0F;
                b.begin(7, DefaultVertexFormat.POSITION_TEX_NORMAL);
                b.vertex(aa, ad, -hh).texture(af, ag).normal(0.0F, 0.0F, -1.0F).nextVertex();
                b.vertex(ab, ad, -hh).texture(ae, ag).normal(0.0F, 0.0F, -1.0F).nextVertex();
                b.vertex(ab, ac, -hh).texture(ae, ah).normal(0.0F, 0.0F, -1.0F).nextVertex();
                b.vertex(aa, ac, -hh).texture(af, ah).normal(0.0F, 0.0F, -1.0F).nextVertex();
                b.vertex(aa, ac, hh).texture(m, o).normal(0.0F, 0.0F, 1.0F).nextVertex();
                b.vertex(ab, ac, hh).texture(n, o).normal(0.0F, 0.0F, 1.0F).nextVertex();
                b.vertex(ab, ad, hh).texture(n, p).normal(0.0F, 0.0F, 1.0F).nextVertex();
                b.vertex(aa, ad, hh).texture(m, p).normal(0.0F, 0.0F, 1.0F).nextVertex();
                b.vertex(aa, ac, -hh).texture(q, s).normal(0.0F, 1.0F, 0.0F).nextVertex();
                b.vertex(ab, ac, -hh).texture(r, s).normal(0.0F, 1.0F, 0.0F).nextVertex();
                b.vertex(ab, ac, hh).texture(r, t).normal(0.0F, 1.0F, 0.0F).nextVertex();
                b.vertex(aa, ac, hh).texture(q, t).normal(0.0F, 1.0F, 0.0F).nextVertex();
                b.vertex(aa, ad, hh).texture(q, s).normal(0.0F, -1.0F, 0.0F).nextVertex();
                b.vertex(ab, ad, hh).texture(r, s).normal(0.0F, -1.0F, 0.0F).nextVertex();
                b.vertex(ab, ad, -hh).texture(r, t).normal(0.0F, -1.0F, 0.0F).nextVertex();
                b.vertex(aa, ad, -hh).texture(q, t).normal(0.0F, -1.0F, 0.0F).nextVertex();
                b.vertex(aa, ac, hh).texture(v, wv).normal(-1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(aa, ad, hh).texture(v, x).normal(-1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(aa, ad, -hh).texture(u, x).normal(-1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(aa, ac, -hh).texture(u, wv).normal(-1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(ab, ac, -hh).texture(v, wv).normal(1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(ab, ad, -hh).texture(v, x).normal(1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(ab, ad, hh).texture(u, x).normal(1.0F, 0.0F, 0.0F).nextVertex();
                b.vertex(ab, ac, hh).texture(u, wv).normal(1.0F, 0.0F, 0.0F).nextVertex();
                tess.end();
            }
        }
    }

    private int uniformLight(PaintingEntity p) {
        final int frame = PlayerLod.frame();
        int[] c = LIGHT.get(p);
        if (c != null && frame - c[0] < 10) {
            return c[1];
        }
        final PaintingEntity.Motive m = p.motive;
        int common = -2;
        final Direction dir = p.direction;
        for (int y = 0; y < m.width / 16 && common != -1; y++) {
            for (int z = 0; z < m.height / 16; z++) {
                final float cx = -m.width / 2.0F + y * 16 + 8, cy = -m.height / 2.0F + z * 16 + 8;
                int i = MathHelper.floor(p.x),
                        j = MathHelper.floor(p.y + cy / 16.0F),
                        k = MathHelper.floor(p.z);
                if (dir == Direction.NORTH) {
                    i = MathHelper.floor(p.x + cx / 16.0F);
                } else if (dir == Direction.WEST) {
                    k = MathHelper.floor(p.z - cx / 16.0F);
                } else if (dir == Direction.SOUTH) {
                    i = MathHelper.floor(p.x - cx / 16.0F);
                } else if (dir == Direction.EAST) {
                    k = MathHelper.floor(p.z + cx / 16.0F);
                }
                final int l = this.dispatcher.world.getLightColor(new BlockPos(i, j, k), 0);
                if (common == -2) {
                    common = l;
                } else if (common != l) {
                    common = -1;
                    break;
                }
            }
        }
        if (common == -2) {
            common = -1;
        }
        if (c == null) {
            c = new int[2];
            LIGHT.put(p, c);
        }
        c[0] = frame;
        c[1] = common;
        return common;
    }
}
