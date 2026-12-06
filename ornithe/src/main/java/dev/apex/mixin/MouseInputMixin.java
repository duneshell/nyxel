package dev.apex.mixin;

import dev.apex.misc.Pacer;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseInput.class)
public abstract class MouseInputMixin {
    @Shadow public int dx;
    @Shadow public int dy;

    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void nyxel$fresh(CallbackInfo ci) {
        Pacer.inputNow();
        dev.apex.misc.Hitchless.mouseRead();
    }

    @Inject(method = "lock()V", at = @At("HEAD"), require = 0)
    private void nyxel$locked(CallbackInfo ci) {
        dev.apex.misc.Hitchless.grabbed(true);
    }

    @Inject(method = "unlock()V", at = @At("HEAD"), require = 0)
    private void nyxel$unlocked(CallbackInfo ci) {
        dev.apex.misc.Hitchless.grabbed(false);
    }
}
