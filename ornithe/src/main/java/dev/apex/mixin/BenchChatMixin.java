package dev.apex.mixin;

import dev.apex.ui.Bench;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The measuring commands {@code /nyxelbench} is handled here and never sent to the server. */
@Mixin(LocalClientPlayerEntity.class)
public abstract class BenchChatMixin {
    @Inject(
            method = "sendChat(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$bench(String message, CallbackInfo ci) {
        if (Bench.command(message)) {
            ci.cancel();
        }
    }
}
