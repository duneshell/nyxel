package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityRenderDispatcher.class)
public interface DispatcherSolidAccessor {
    @Accessor("solidRender")
    boolean apex$solid();
}
