package dev.apex.mixin;

import dev.apex.misc.HitReg;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class HitRegMixin {
    @Inject(
            method =
                    "attackEntity(Lnet/minecraft/entity/living/player/PlayerEntity;Lnet/minecraft/entity/Entity;)V",
            at = @At("HEAD"),
            require = 0)
    private void nyxel$attack(PlayerEntity player, Entity target, CallbackInfo ci) {
        HitReg.attack(target);
    }
}
