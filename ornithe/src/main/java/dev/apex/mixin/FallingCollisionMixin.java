package dev.apex.mixin;

import java.util.Collections;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = World.class, priority = 1500)
public abstract class FallingCollisionMixin {
    @Redirect(
            method = "getCollisions",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/World;getEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/util/List;"),
            require = 0)
    private List<Entity> apex$noEntities(World w, Entity e, Box b) {
        if (w.isClient && e instanceof FallingBlockEntity) {
            return Collections.emptyList();
        }
        return w.getEntities(e, b);
    }
}
