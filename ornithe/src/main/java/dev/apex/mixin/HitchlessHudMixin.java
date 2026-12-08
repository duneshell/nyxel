package dev.apex.mixin;

import dev.apex.misc.Hitchless;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class HitchlessHudMixin {
    @Inject(method = "render(FJ)V", require = 0, at = @At("HEAD"))
    private void nyxel$tickSnap(float t, long l, CallbackInfo ci) {
        Hitchless.tickSnap(t);
    }

    @Inject(
            method = "render(FJ)V",
            require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;render(F)V"))
    private void nyxel$worldDone(float t, long l, CallbackInfo ci) {
        Hitchless.worldDone();
    }
}
