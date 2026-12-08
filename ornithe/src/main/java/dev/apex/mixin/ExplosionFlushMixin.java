package dev.apex.mixin;

import dev.apex.misc.ExplosionBatch;
import net.minecraft.client.entity.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleManager.class, priority = 2000)
public abstract class ExplosionFlushMixin {
    @Inject(
            method = "renderLitParticles(Lnet/minecraft/entity/Entity;F)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$flush(net.minecraft.entity.Entity e, float f, CallbackInfo ci) {
        ExplosionBatch.flush();
    }
}
