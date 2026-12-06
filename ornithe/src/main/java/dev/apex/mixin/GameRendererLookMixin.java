package dev.apex.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GameRenderer.class)
public abstract class GameRendererLookMixin {
    @org.spongepowered.asm.mixin.injection.Inject(method = "setupGuiState()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$noGuiSetup(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (dev.apex.misc.Hitchless.frameSkipped) {
            ci.cancel();
        }
    }
}
