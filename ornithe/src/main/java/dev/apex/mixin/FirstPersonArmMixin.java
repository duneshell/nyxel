package dev.apex.mixin;

import dev.apex.misc.EntityEngine;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerRenderer.class, priority = 500)
public abstract class FirstPersonArmMixin {
    @Inject(
            method = {"renderPlayerRightHandModel", "renderPlayerLeftHandModel"},
            at = @At("HEAD"),
            require = 0)
    private void apex$enter(ClientPlayerEntity p, CallbackInfo ci) {
        EntityEngine.partsOn++;
    }

    @Inject(
            method = {"renderPlayerRightHandModel", "renderPlayerLeftHandModel"},
            at = @At("RETURN"),
            require = 0)
    private void apex$leave(ClientPlayerEntity p, CallbackInfo ci) {
        if (EntityEngine.partsOn > 0) {
            EntityEngine.partsOn--;
        }
    }
}
