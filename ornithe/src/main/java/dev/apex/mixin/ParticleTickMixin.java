package dev.apex.mixin;

import dev.apex.misc.ParticleEngine;
import dev.apex.misc.ParticleFork;
import java.util.List;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.entity.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleManager.class, priority = 400)
public abstract class ParticleTickMixin implements ParticleFork.Host {
    @Shadow
    private void tickParticle(Particle particle) {}

    @Shadow
    public void addParticle(Particle particle) {}

    @Override
    public void apex$forkTick(Particle p) {
        this.tickParticle(p);
    }

    @Override
    public void apex$forkAdd(Particle p) {
        this.addParticle(p);
    }

    @Inject(
            method = "addParticle(Lnet/minecraft/client/entity/particle/Particle;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$capture(Particle particle, CallbackInfo ci) {
        if (ParticleFork.capture(particle)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void apex$stamp(CallbackInfo ci) {
        ParticleEngine.nextTick();
    }

    @Inject(
            method = "tickParticles(Ljava/util/List;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$tickList(List<Particle> list, CallbackInfo ci) {
        if (!ParticleEngine.enabled()) {
            return;
        }
        boolean any = false;
        if (ParticleFork.tick(list, this)) {
            for (int i = 0; i < list.size(); i++) {
                any |= list.get(i).removed;
            }
        } else
            for (int i = 0; i < list.size(); i++) {
                Particle p = list.get(i);
                this.tickParticle(p);
                any |= p.removed;
            }
        if (any) {
            ParticleEngine.compact(list, p -> p.removed);
        }
        ci.cancel();
    }
}
