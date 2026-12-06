package dev.apex.mixin;

import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ButtonWidget.class)
public interface ButtonHoverAccessor {
    @Accessor("hovered")
    void nyxel$setHovered(boolean hovered);

    @Accessor("width")
    int nyxel$width();

    @Accessor("height")
    int nyxel$height();
}
