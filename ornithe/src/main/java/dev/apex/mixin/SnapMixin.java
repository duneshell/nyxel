package dev.apex.mixin;

import dev.apex.misc.Snap;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class SnapMixin {
    @Inject(method = "updatePositionAndAngles(DDDFFIZ)V", at = @At("HEAD"), require = 0)
    private void nyxel$before(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            int steps,
            boolean bl,
            CallbackInfo ci) {
        Snap.before((Entity) (Object) this);
    }

    @Inject(method = "updatePositionAndAngles(DDDFFIZ)V", at = @At("RETURN"), require = 0)
    private void nyxel$after(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            int steps,
            boolean bl,
            CallbackInfo ci) {
        Snap.after((Entity) (Object) this);
    }
}
