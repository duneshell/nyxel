package dev.apex.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apex.misc.Overscan;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderTarget.class)
public abstract class OverscanTargetMixin {
    @Inject(method = "bindWrite(Z)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$osBind(boolean setViewport, CallbackInfo ci) {
        if (Overscan.bind((RenderTarget) (Object) this, setViewport)) {
            ci.cancel();
        }
    }

    @Inject(method = "unbindWrite()V", at = @At("HEAD"), require = 0)
    private void nyxel$unbind(CallbackInfo ci) {
        dev.apex.mc.FramePasses.dropScreen();
    }
}
