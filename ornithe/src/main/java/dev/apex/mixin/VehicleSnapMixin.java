package dev.apex.mixin;

import dev.apex.misc.NetLerp;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({
    net.minecraft.entity.vehicle.BoatEntity.class,
    net.minecraft.entity.vehicle.MinecartEntity.class
})
public abstract class VehicleSnapMixin {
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
        if (NetLerp.receive((Entity) (Object) this, x, y, z, yaw, pitch)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void nyxel$tick(CallbackInfo ci) {
        NetLerp.tick((Entity) (Object) this);
    }

    @Inject(method = "tick()V", at = @At("TAIL"), require = 0)
    private void nyxel$tickEnd(CallbackInfo ci) {
        NetLerp.tickEnd((Entity) (Object) this);
    }
}
