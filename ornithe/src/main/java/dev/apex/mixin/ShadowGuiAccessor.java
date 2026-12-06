package dev.apex.mixin;

import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameGui.class)
public interface ShadowGuiAccessor {
    @Accessor("titleTime")
    int nyxel$titleTime();

    @Accessor("overlayMessageTimer")
    int nyxel$overlayTimer();
}
