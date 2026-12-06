package dev.apex.mixin;

import net.minecraft.client.render.model.Quad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Quad.class)
public interface ModelQuadAccessor {
    @Accessor("flipNormal")
    boolean apex$flipNormal();
}
