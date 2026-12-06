package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.HudHold;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class HudBlendMixin {
    @Inject(method = "blendFuncSeparate(IIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$hudAlpha(int s, int d, int sa, int da, CallbackInfo ci) {
        if (HudHold.inside && (sa != 1 || da != 771)) {
            ci.cancel();
            GlStateManager.blendFuncSeparate(s, d, 1, 771);
        }
    }

    @Inject(method = "blendFunc(II)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$hudAlpha2(int s, int d, CallbackInfo ci) {
        if (HudHold.inside) {
            ci.cancel();
            GlStateManager.blendFuncSeparate(s, d, 1, 771);
        }
    }
}
