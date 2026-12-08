package dev.apex.mixin;

import dev.apex.misc.ShadowBatch;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class ShadowBatchMixin {
    @Shadow @Final protected EntityRenderDispatcher dispatcher;
    @Shadow protected float shadowSize;

    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$shadow(
            Entity entity, double d, double e, double f, float g, float h, CallbackInfo ci) {
        if (ShadowBatch.add(this.dispatcher, entity, this.shadowSize, d, e, f, g, h)) {
            ci.cancel();
        }
    }
}
