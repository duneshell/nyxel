package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityRenderer.class)
public interface RendererFireInvoker {
    @Invoker("renderOnFire")
    void apex$fire(net.minecraft.entity.Entity e, double x, double y, double z, float pt);
}
