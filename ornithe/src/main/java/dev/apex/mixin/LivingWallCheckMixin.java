package dev.apex.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class LivingWallCheckMixin {
    @Redirect(
            method = "baseTick()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/entity/living/LivingEntity;isInWall()Z"))
    private boolean apex$wallLiving(LivingEntity self) {
        return apex$remote(self) ? false : self.isInWall();
    }

    @Redirect(
            method = "baseTick()V",
            require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;isInWall()Z"))
    private boolean apex$wallEntity(Entity self) {
        return apex$remote(self) ? false : self.isInWall();
    }

    private static boolean apex$remote(Entity e) {
        return (e.world != null)
                && e.world.isClient
                && !(e
                        instanceof
                        net.minecraft.client.entity.living.player.LocalClientPlayerEntity);
    }
}
