package dev.apex.mixin;

import dev.apex.misc.NetLerp;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class SwingMixin {
    @Inject(method = "getHandSwingProcess(F)F", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$swing(float t, CallbackInfoReturnable<Float> cir) {
        final float p = NetLerp.swingProgress((LivingEntity) (Object) this);
        if (p >= 0.0F) {
            cir.setReturnValue(p);
        }
    }
}
