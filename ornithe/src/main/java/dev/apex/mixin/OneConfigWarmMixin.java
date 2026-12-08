package dev.apex.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
        targets = "org.polyfrost.oneconfig.internal.ui.compose.impls.OneConfigUIScreen",
        remap = false)
public abstract class OneConfigWarmMixin {
    private static long nyxel$last;

    @Inject(
            method = "warmStep(Z)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false)
    private static void nyxel$spread(boolean allowed, CallbackInfoReturnable<Boolean> cir) {
        final long now = System.nanoTime();
        if (now - nyxel$last < 100_000_000L) {
            cir.setReturnValue(Boolean.FALSE);
            return;
        }
        nyxel$last = now;
    }
}
