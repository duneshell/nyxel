package dev.apex.mixin;

import dev.apex.misc.ShadowBatch;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class ShadowPassMixin {
    @Inject(method = "renderEntities", at = @At("HEAD"), require = 0)
    private void nyxel$shadowsBegin(
            Entity camera, Culler culler, float tickDelta, CallbackInfo ci) {
        ShadowBatch.begin();
    }

    @Inject(method = "renderEntities", at = @At("RETURN"), require = 0)
    private void nyxel$shadowsEnd(Entity camera, Culler culler, float tickDelta, CallbackInfo ci) {
        ShadowBatch.end();
    }
}
