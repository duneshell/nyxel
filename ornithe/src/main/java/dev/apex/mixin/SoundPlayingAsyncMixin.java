package dev.apex.mixin;

import dev.apex.misc.SoundAsync;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.sound.system.SoundEngine$System", remap = false)
public abstract class SoundPlayingAsyncMixin {
    @Shadow
    public abstract boolean playing(String id);

    @Inject(
            method = "playing(Ljava/lang/String;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$playing(String id, CallbackInfoReturnable<Boolean> cir) {
        if (SoundAsync.isWorker()) {
            return;
        }
        final int s = SoundAsync.state(id);
        if (s == 2) {
            SoundAsync.refresh(id, () -> this.playing(id));
        }
        cir.setReturnValue(s != 0);
    }
}
