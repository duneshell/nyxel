package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Props;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityRenderer.class, priority = 2000)
public abstract class EntityFireListMixin<T extends Entity> {
    @Shadow @org.spongepowered.asm.mixin.Final
    protected net.minecraft.client.render.entity.EntityRenderDispatcher dispatcher;

    @Shadow
    public abstract void bindTexture(net.minecraft.resource.Identifier id);

    @Inject(
            method = "renderOnFire(Lnet/minecraft/entity/Entity;DDDF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$fire(Entity entity, double d, double e, double f, float g, CallbackInfo ci) {
        final float h = entity.width * 1.4F;
        if (h <= 0.0F) {
            return;
        }
        final float height = entity.height / h;
        final float l0 = (float) (entity.y - entity.getShape().minY);
        final int w = Math.min(0x3FFF, Math.max(0, Math.round(entity.width * 1000.0F)));
        final int hh = Math.min(0x3FFF, Math.max(0, Math.round(entity.height * 1000.0F)));
        final int ll = Math.min(0x3FFF, Math.max(0, Math.round(l0 * 1000.0F) + 8000));
        final long key = Props.key(7, (long) w << 28 | (long) hh << 14 | ll);
        ci.cancel();
        GlStateManager.disableLighting();
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        GlStateManager.scalef(h, h, h);
        GlStateManager.rotatef(-this.dispatcher.cameraYaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.translatef(0.0F, 0.0F, -0.3F + (int) height * 0.02F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.bindTexture(TextureAtlas.BLOCKS_LOCATION);
        if (!Props.replay(key)) {
            final TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
            final TextureAtlasSprite s0 = atlas.getSprite("minecraft:blocks/fire_layer_0");
            final TextureAtlasSprite s1 = atlas.getSprite("minecraft:blocks/fire_layer_1");
            final Tessellator tessellator = Tessellator.getInstance();
            final BufferBuilder bb = tessellator.getBuilder();
            float i = 0.5F, k = height, l = l0, m = 0.0F;
            int n = 0;
            bb.begin(7, DefaultVertexFormat.POSITION_TEX);
            while (k > 0.0F) {
                final TextureAtlasSprite s = n % 2 == 0 ? s0 : s1;
                float u0 = s.getUMin(), v0 = s.getVMin(), u1 = s.getUMax(), v1 = s.getVMax();
                if (n / 2 % 2 == 0) {
                    final float t = u1;
                    u1 = u0;
                    u0 = t;
                }
                bb.vertex(i, 0.0F - l, m).texture(u1, v1).nextVertex();
                bb.vertex(-i, 0.0F - l, m).texture(u0, v1).nextVertex();
                bb.vertex(-i, 1.4F - l, m).texture(u0, v0).nextVertex();
                bb.vertex(i, 1.4F - l, m).texture(u1, v0).nextVertex();
                k -= 0.45F;
                l -= 0.45F;
                i *= 0.9F;
                m += 0.03F;
                n++;
            }
            tessellator.end();
            Props.done();
        }
        GlStateManager.popMatrix();
        GlStateManager.enableLighting();
    }
}
