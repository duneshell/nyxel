package dev.apex.mixin;

import dev.apex.misc.NetLerp;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class NetLerpMixin {
    @Inject(
            method = "updatePositionAndAngles(DDDFFIZ)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void nyxel$receive(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            int steps,
            boolean bl,
            CallbackInfo ci) {
        if (NetLerp.receive((LivingEntity) (Object) this, x, y, z, yaw, pitch)) {
            ci.cancel();
        }
    }

    @Inject(method = "setHeadYaw(F)V", at = @At("HEAD"), require = 0)
    private void nyxel$head(float yaw, CallbackInfo ci) {
        NetLerp.head((LivingEntity) (Object) this, yaw);
    }

    @Inject(method = "tickAi()V", at = @At("HEAD"), require = 0)
    private void nyxel$tick(CallbackInfo ci) {
        NetLerp.tick((LivingEntity) (Object) this);
    }

    @Inject(method = "tickAi()V", at = @At("TAIL"), require = 0)
    private void nyxel$tickEnd(CallbackInfo ci) {
        NetLerp.tickEnd((LivingEntity) (Object) this);
    }
}
