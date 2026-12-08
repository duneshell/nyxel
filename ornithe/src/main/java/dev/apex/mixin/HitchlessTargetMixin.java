package dev.apex.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apex.misc.Hitchless;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderTarget.class)
public abstract class HitchlessTargetMixin {
    @Inject(method = "draw(II)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$toHitchless(int w, int h, CallbackInfo ci) {
        final RenderTarget self = (RenderTarget) (Object) this;
        if (Hitchless.ownsWindow()
                && self == Minecraft.getInstance().getRenderTarget()
                && Hitchless.present(self, w, h)) {
            ci.cancel();
        }
    }
}
