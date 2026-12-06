package dev.apex.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererLightInvoker {
    @Invoker("enableLightMap")
    void nyxel$enableLightMap();

    @Invoker("shouldRenderBlockOutline")
    boolean nyxel$outline();

    @org.spongepowered.asm.mixin.gen.Accessor("fogRed")
    float nyxel$fogRed();

    @org.spongepowered.asm.mixin.gen.Accessor("fogGreen")
    float nyxel$fogGreen();

    @org.spongepowered.asm.mixin.gen.Accessor("fogBlue")
    float nyxel$fogBlue();
}
