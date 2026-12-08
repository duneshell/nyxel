package dev.apex.mixin;

import dev.apex.misc.ParticleEngine;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, priority = 400)
public abstract class ParticleMoveMixin {
    @Inject(method = "move(DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$particleMove(double d, double e, double f, CallbackInfo ci) {
        if ((Object) this instanceof Particle
                && ParticleEngine.enabled()
                && ParticleEngine.move((Entity) (Object) this, d, e, f)) {
            ci.cancel();
        }
    }
}
