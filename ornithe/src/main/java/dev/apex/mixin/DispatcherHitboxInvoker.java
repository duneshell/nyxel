package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityRenderDispatcher.class)
public interface DispatcherHitboxInvoker {
    @Invoker("renderHitbox")
    void apex$hitbox(
            net.minecraft.entity.Entity e, double x, double y, double z, float yaw, float pt);
}
