package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.misc.BorderGeometry;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;
import net.minecraft.world.border.WorldBorder;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldBorderMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private TextureManager textureManager;
    @Shadow private ClientWorld world;
    @Shadow @Final private static Identifier WORLD_BORDER_LOCATION;

    @Unique private final BorderGeometry apex$border = new BorderGeometry();
    @Unique private ByteBuffer apex$bb;
    @Unique private boolean apex$failed;

    @Inject(
            method = "renderWorldBorder(Lnet/minecraft/entity/Entity;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$border(Entity entity, float pt, CallbackInfo ci) {
        if (this.apex$failed) {
            return;
        }
        WorldBorder border = this.world.getWorldBorder();
        double d = this.minecraft.options.viewDistance * 16;
        ci.cancel();
        if (entity.x < border.getMaxX() - d
                && entity.x > border.getMinX() + d
                && entity.z < border.getMaxZ() - d
                && entity.z > border.getMinZ() + d) {
            return;
        }
        double e = 1.0 - border.getDistanceFrom(entity) / d;
        e = Math.pow(e, 4.0);
        double g = entity.prevTickX + (entity.x - entity.prevTickX) * pt;
        double h = entity.prevTickY + (entity.y - entity.prevTickY) * pt;
        double i = entity.prevTickZ + (entity.z - entity.prevTickZ) * pt;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 1, 1, 0);
        this.textureManager.bind(WORLD_BORDER_LOCATION);
        GlStateManager.depthMask(false);
        GlStateManager.pushMatrix();
        int color = border.getStatus().getColor();
        float red = (color >> 16 & 0xFF) / 255.0F;
        float green = (color >> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        GlStateManager.color4f(red, green, blue, (float) e);
        GlStateManager.polygonOffset(-3.0F, -3.0F);
        GlStateManager.enablePolygonOffset();
        GlStateManager.alphaFunc(516, 0.1F);
        GlStateManager.enableAlphaTest();
        GlStateManager.disableCull();
        float scroll = (float) (Minecraft.getTime() % 3000L) / 3000.0F;

        BorderGeometry geo = this.apex$border;
        geo.update(g, i, d, border.getMinX(), border.getMaxX(), border.getMinZ(), border.getMaxZ());
        if (geo.vertices > 0) {
            try {
                this.apex$draw(geo, g, h, i, scroll);
            } catch (Throwable t) {
                this.apex$failed = true;
                Apex.LOG.warn("World border cache switched off: {}", t.toString());
            }
        }

        GlStateManager.enableCull();
        GlStateManager.disableAlphaTest();
        GlStateManager.polygonOffset(0.0F, 0.0F);
        GlStateManager.disablePolygonOffset();
        GlStateManager.enableAlphaTest();
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
        GlStateManager.depthMask(true);
    }

    @Unique
    private void apex$draw(BorderGeometry geo, double g, double h, double i, float scroll) {
        int need = geo.vertices * 20;
        if (this.apex$bb == null || this.apex$bb.capacity() < need) {
            this.apex$bb =
                    ByteBuffer.allocateDirect(Math.max(need, 20 * 4 * 512))
                            .order(ByteOrder.nativeOrder());
        }
        ByteBuffer b = this.apex$bb;
        b.clear();
        float[] data = geo.data;
        for (int k = 0, n = geo.vertices * 5; k < n; k++) {
            b.putFloat(data[k]);
        }
        GlStateManager.translated(geo.anchorX - g, -h, geo.anchorZ - i);
        GlStateManager.matrixMode(5890);
        GlStateManager.pushMatrix();
        GlStateManager.translatef(scroll, scroll, 0.0F);
        b.position(0);
        b.limit(need);
        final int first =
                dev.apex.misc.ImmediateVao.begin(
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX,
                        b,
                        geo.vertices);
        if (first >= 0) {
            try {
                GL11.glDrawArrays(GL11.GL_QUADS, first, geo.vertices);
            } finally {
                dev.apex.misc.ImmediateVao.end();
                b.clear();
                GlStateManager.popMatrix();
                GlStateManager.matrixMode(5888);
            }
            return;
        }
        b.clear();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        try {
            b.position(0);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 20, b);
            b.position(12);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 20, b);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, geo.vertices);
        } finally {
            b.clear();
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(5888);
        }
    }
}
