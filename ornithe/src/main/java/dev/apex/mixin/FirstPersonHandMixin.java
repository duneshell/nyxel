package dev.apex.mixin;

import dev.apex.misc.Legion;
import net.minecraft.client.render.HeldItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HeldItemRenderer.class, priority = 500)
public abstract class FirstPersonHandMixin {
    @Inject(method = "renderInFirstPerson(F)V", at = @At("HEAD"), require = 0)
    private void apex$open(float f, CallbackInfo ci) {
        Legion.begin();
    }

    @Inject(method = "renderInFirstPerson(F)V", at = @At("RETURN"), require = 0)
    private void apex$close(float f, CallbackInfo ci) {
        Legion.end();
    }
}
