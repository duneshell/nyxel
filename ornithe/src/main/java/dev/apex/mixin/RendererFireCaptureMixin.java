package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class RendererFireCaptureMixin {
    @Inject(method = "renderOnFire", at = @At("HEAD"), cancellable = true)
    private void apex$noFireInCapture(
            net.minecraft.entity.Entity e,
            double x,
            double y,
            double z,
            float pt,
            CallbackInfo ci) {
        if (dev.apex.misc.Tableau.capturing) {
            ci.cancel();
        }
    }
}
