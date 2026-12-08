package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityRenderer.class)
public interface EntityRendererBind {
    @Invoker("bindTexture")
    boolean apex$bindTexture(Entity entity);

    @Invoker("renderNameTag")
    void apex$renderNameTag(Entity entity, double x, double y, double z);
}
