package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.client.entity.particle.FireworksParticles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireworksParticles.Starter.class)
public abstract class FireworkStarterMixin {
    private static int apex$tick = -1;
    private static long apex$used;
    private static long apex$start;

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$budgetHead(CallbackInfo ci) {
        final int budget = ApexConfig.fireworkBudgetMicros;
        if (budget <= 0) {
            apex$start = 0L;
            return;
        }
        final int now = dev.apex.misc.ParticleEngine.tick;
        if (now != apex$tick) {
            apex$tick = now;
            apex$used = 0L;
        }
        if (apex$used > budget * 1000L) {
            ci.cancel();
            apex$start = 0L;
            return;
        }
        apex$start = System.nanoTime();
    }

    @Inject(method = "tick()V", at = @At("RETURN"), require = 0)
    private void apex$budgetTail(CallbackInfo ci) {
        if (apex$start != 0L) {
            apex$used += System.nanoTime() - apex$start;
            apex$start = 0L;
        }
    }
}
