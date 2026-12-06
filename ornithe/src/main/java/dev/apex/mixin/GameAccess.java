package dev.apex.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface GameAccess {
    @Invoker("onResolutionChanged")
    void apex$resolutionChanged(int width, int height);

    @Accessor("fullscreen")
    boolean apex$fullscreen();
}
