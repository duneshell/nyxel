package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import dev.apex.misc.LegionState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GLX.class, priority = 1700)
public abstract class LegionGlxMixin {
    @Inject(method = "multiTexCoord2f(IFF)V", at = @At("HEAD"), require = 0)
    private static void apex$lLight(int unit, float u, float v, CallbackInfo ci) {
        LegionState.lightmap(unit, u, v);
    }
}
