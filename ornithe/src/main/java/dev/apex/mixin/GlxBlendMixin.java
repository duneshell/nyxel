package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import dev.apex.misc.LegionState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GLX.class)
public abstract class GlxBlendMixin {
    @Shadow
    private static boolean separateBlend;

    @Inject(method = "blendFuncSeparate(IIII)V", at = @At("HEAD"), require = 0)
    private static void apex$blendSep(int s, int d, int sa, int da, CallbackInfo ci) {
        if (separateBlend) {
            LegionState.blendFuncSeparate(s, d, sa, da);
        } else {
            LegionState.blendFunc(s, d);
        }
    }
}
