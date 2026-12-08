package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.Legion;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class FireQuadMixin {
    @Shadow @Final protected EntityRenderDispatcher dispatcher;

    private static final HashMap<Long, int[]> apex$meshes = new HashMap<>();
    private static int apex$gen = -1;

    @Inject(
            method = "renderOnFire(Lnet/minecraft/entity/Entity;DDDF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$legion(
            Entity entity, double d, double e, double f, float g, CallbackInfo ci) {
        if (!Legion.on()) {
            return;
        }
        final float l = (float) (entity.y - entity.getShape().minY);
        if (l != 0.0F) {
            return;
        }
        if (apex$gen != dev.apex.misc.Reload.gen) {
            apex$gen = dev.apex.misc.Reload.gen;
            apex$meshes.clear();
        }
        final float h = entity.width * 1.4F;
        final long key =
                ((long) Float.floatToIntBits(entity.width) << 32)
                        | (Float.floatToIntBits(entity.height) & 0xFFFFFFFFL);
        int[] mesh = apex$meshes.get(key);
        if (mesh == null) {
            if (apex$meshes.size() > 96) {
                return;
            }
            final TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
            final TextureAtlasSprite s0 = atlas.getSprite("minecraft:blocks/fire_layer_0"),
                    s1 = atlas.getSprite("minecraft:blocks/fire_layer_1");
            float k = entity.height / h, i = 0.5F, m = 0.0F, ll = 0.0F;
            final java.util.ArrayList<float[]> quads = new java.util.ArrayList<>();
            for (int n = 0; k > 0.0F; n++) {
                final TextureAtlasSprite sp = n % 2 == 0 ? s0 : s1;
                float o = sp.getUMin(), p = sp.getVMin(), q = sp.getUMax(), r = sp.getVMax();
                if (n / 2 % 2 == 0) {
                    final float t = q;
                    q = o;
                    o = t;
                }
                quads.add(
                        new float[] {
                            i, 0.0F - ll, m, q, r, -i, 0.0F - ll, m, o, r, -i, 1.4F - ll, m, o, p,
                            i, 1.4F - ll, m, q, p
                        });
                k -= 0.45F;
                ll += 0.45F;
                i *= 0.9F;
                m += 0.03F;
                if (quads.size() > 32) {
                    return;
                }
            }
            final float[] pv = new float[quads.size() * 32];
            final int[] col = new int[quads.size() * 4];
            for (int qd = 0; qd < quads.size(); qd++) {
                final float[] a = quads.get(qd);
                for (int v = 0; v < 4; v++) {
                    final int w = qd * 32 + v * 8;
                    pv[w] = a[v * 5];
                    pv[w + 1] = a[v * 5 + 1];
                    pv[w + 2] = a[v * 5 + 2];
                    pv[w + 3] = a[v * 5 + 3];
                    pv[w + 4] = a[v * 5 + 4];
                    pv[w + 6] = 1.0F;
                    col[qd * 4 + v] = -1;
                }
            }
            mesh = Legion.colouredMesh(pv, col);
            apex$meshes.put(key, mesh);
        }
        if (mesh.length == 0) {
            return;
        }
        GlStateManager.disableLighting();
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        GlStateManager.scalef(h, h, h);
        GlStateManager.rotatef(-this.dispatcher.cameraYaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.translatef(0.0F, 0.0F, -0.3F + (int) (entity.height / h) * 0.02F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.dispatcher.textureManager.bind(TextureAtlas.BLOCKS_LOCATION);
        final boolean took = Legion.colouredQueue(mesh);
        GlStateManager.popMatrix();
        GlStateManager.enableLighting();
        if (took) {
            ci.cancel();
        }
    }
}
