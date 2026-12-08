package dev.apex.mixin;

import dev.apex.misc.Extras;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldRenderer.class)
public abstract class ParticleSpawnMixin {
    @Inject(
            method = "tryAddParticle(IZDDDDDD[I)Lnet/minecraft/client/entity/particle/Particle;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$spawn(
            int id,
            boolean ignoreRange,
            double x,
            double y,
            double z,
            double vx,
            double vy,
            double vz,
            int[] args,
            CallbackInfoReturnable<Particle> cir) {
        if (!Extras.particleAllowed(id)) {
            cir.setReturnValue(null);
        }
    }
}
