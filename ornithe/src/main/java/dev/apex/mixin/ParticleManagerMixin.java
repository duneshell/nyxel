package dev.apex.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.apex.misc.ParticleCull;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.entity.particle.ParticleManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public abstract class ParticleManagerMixin {
    @Inject(
            method =
                    "addBlockMiningParticles(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$noBreak(
            net.minecraft.util.math.BlockPos pos,
            net.minecraft.block.state.BlockState state,
            CallbackInfo ci) {
        if (!dev.apex.ApexConfig.particlesAll) {
            ci.cancel();
        }
    }

    @Inject(
            method =
                    "addBlockMiningParticles(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Direction;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$noMining(
            net.minecraft.util.math.BlockPos pos,
            net.minecraft.util.math.Direction dir,
            CallbackInfo ci) {
        if (!dev.apex.ApexConfig.particlesAll) {
            ci.cancel();
        }
    }

    @Inject(method = "renderParticles(Lnet/minecraft/entity/Entity;F)V", at = @At("HEAD"))
    private void apex$begin(Entity view, float partialTicks, CallbackInfo ci) {
        ParticleCull.begin(view, partialTicks);
        dev.apex.misc.HitchShadow.particlesBegin(partialTicks);
    }

    @Inject(
            method = "renderLitParticles(Lnet/minecraft/entity/Entity;F)V",
            at = @At("HEAD"),
            require = 0)
    private void nyxel$litBegin(Entity view, float partialTicks, CallbackInfo ci) {
        dev.apex.misc.HitchShadow.litBegin();
    }

    @Inject(
            method = "renderLitParticles(Lnet/minecraft/entity/Entity;F)V",
            at = @At("RETURN"),
            require = 0)
    private void nyxel$litEnd(Entity view, float partialTicks, CallbackInfo ci) {
        dev.apex.misc.HitchShadow.litEnd();
    }

    @Inject(method = "renderParticles(Lnet/minecraft/entity/Entity;F)V", at = @At("RETURN"))
    private void nyxel$shadowEnd(Entity view, float partialTicks, CallbackInfo ci) {
        dev.apex.misc.HitchShadow.particlesEnd();
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "renderParticles(Lnet/minecraft/entity/Entity;F)V",
            require = 0,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V"))
    private void nyxel$shadowBatch(
            com.mojang.blaze3d.vertex.Tessellator t,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> op) {
        dev.apex.misc.HitchShadow.batchEnd(t.getBuilder());
        op.call(t);
    }

    @Redirect(
            method = "renderParticles(Lnet/minecraft/entity/Entity;F)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/entity/particle/Particle;render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private void apex$render(
            Particle fx,
            BufferBuilder wr,
            Entity view,
            float f1,
            float f2,
            float f3,
            float f4,
            float f5,
            float f6) {
        if (ParticleCull.visible(fx)) {
            dev.apex.misc.HitchShadow.particleBefore(wr);
            fx.render(wr, view, f1, f2, f3, f4, f5, f6);
            dev.apex.misc.HitchShadow.particleAfter(fx, wr);
        }
    }

    @Redirect(
            method = "tickParticle(Lnet/minecraft/client/entity/particle/Particle;)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/entity/particle/Particle;tick()V"),
            require = 0)
    private void apex$tick(Particle fx) {
        if (ParticleCull.dropFar(fx)) {
            fx.remove();
        } else {
            fx.tick();
        }
    }
}
