package dev.apex.mixin;

import dev.apex.misc.NetLerp;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RemoteClientPlayerEntity.class)
public abstract class NetLerpRemoteMixin {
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
        if (NetLerp.receive((RemoteClientPlayerEntity) (Object) this, x, y, z, yaw, pitch)) {
            ci.cancel();
        }
    }

    @Inject(method = "tickAi()V", at = @At("HEAD"), require = 0)
    private void nyxel$tick(CallbackInfo ci) {
        NetLerp.tick((RemoteClientPlayerEntity) (Object) this);
    }

    @Inject(method = "tickAi()V", at = @At("TAIL"), require = 0)
    private void nyxel$tickEnd(CallbackInfo ci) {
        NetLerp.tickEnd((RemoteClientPlayerEntity) (Object) this);
    }
}
