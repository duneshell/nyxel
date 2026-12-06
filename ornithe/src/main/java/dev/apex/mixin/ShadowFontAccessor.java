package dev.apex.mixin;

import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextRenderer.class)
public interface ShadowFontAccessor {
    @Accessor("characterWidths")
    int[] nyxel$widths();

    @Accessor("colors")
    int[] nyxel$colors();

    @Accessor("fontLocation")
    net.minecraft.resource.Identifier nyxel$font();
}
