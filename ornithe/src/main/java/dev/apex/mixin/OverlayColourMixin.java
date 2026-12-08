package dev.apex.mixin;

import dev.apex.misc.LegionState;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LivingEntityRenderer.class, priority = 1700)
public abstract class OverlayColourMixin {
    @Shadow private java.nio.FloatBuffer tintBuffer;

    @Inject(
            method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z",
            at = @At("RETURN"),
            require = 0)
    private void nyxel$ov(
            net.minecraft.entity.living.LivingEntity e,
            float f,
            boolean b,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            LegionState.ovR = tintBuffer.get(0);
            LegionState.ovG = tintBuffer.get(1);
            LegionState.ovB = tintBuffer.get(2);
            LegionState.ovA = tintBuffer.get(3);
        }
    }

    @Inject(method = "tearDownOverlayColor()V", at = @At("HEAD"), require = 0)
    private void nyxel$ovOff(CallbackInfo ci) {
        LegionState.ovA = 0.0F;
    }
}
