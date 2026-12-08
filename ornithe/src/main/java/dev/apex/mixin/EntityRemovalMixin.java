package dev.apex.mixin;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = World.class, priority = 900)
public abstract class EntityRemovalMixin {
    @Redirect(
            method = "tickEntities",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Ljava/util/List;removeAll(Ljava/util/Collection;)Z"),
            require = 0)
    private boolean apex$removeAll(List<?> list, Collection<?> removed) {
        if ((removed.size() < 8) || list.size() < 32) {
            return list.removeAll(removed);
        }
        final HashSet<Object> set = new HashSet<>(removed);
        return list.removeIf(set::contains);
    }
}
