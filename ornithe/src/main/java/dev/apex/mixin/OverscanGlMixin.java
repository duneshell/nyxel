package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.Overscan;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class OverscanGlMixin {
    @Inject(method = "matrixMode(I)V", at = @At("HEAD"), require = 0)
    private static void nyxel$osMode(int mode, CallbackInfo ci) {
        Overscan.matrixMode(mode);
    }

    @Inject(method = "loadIdentity()V", at = @At("RETURN"), require = 0)
    private static void nyxel$osIdentity(CallbackInfo ci) {
        Overscan.identity();
    }

    @Inject(method = "viewport(IIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void nyxel$osViewport(int x, int y, int w, int h, CallbackInfo ci) {
        if (Overscan.viewport(x, y, w, h)) {
            ci.cancel();
        }
    }
}
