package dev.apex.mixin;

import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.Quad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Box.class)
public interface ModelBoxAccessor {
    @Accessor("faces")
    Quad[] apex$faces();
}
