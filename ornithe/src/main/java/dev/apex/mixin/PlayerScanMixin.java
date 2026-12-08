package dev.apex.mixin;

import java.util.Collections;
import java.util.List;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = PlayerEntity.class, priority = 900)
public abstract class PlayerScanMixin {
    @Redirect(
            method = "tickAi",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/World;getEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/util/List;"),
            require = 0)
    private List<Entity> apex$touchScan(World world, Entity self, Box box) {
        if (world.isClient && (Object) this instanceof RemoteClientPlayerEntity) {
            return Collections.emptyList();
        }
        return world.getEntities(self, box);
    }
}
