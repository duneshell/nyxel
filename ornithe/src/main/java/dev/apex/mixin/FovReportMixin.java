package dev.apex.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class FovReportMixin {
    @Inject(method = "getFov(FZ)F", at = @At("RETURN"), require = 0)
    private void nyxel$fov(float t, boolean setting, CallbackInfoReturnable<Float> cir) {
        if (setting) {
            dev.apex.misc.Hitchless.fov(cir.getReturnValueF());
        }
    }
}
