package dev.apex.mixin;

import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface LightmapAccessor {
    @Accessor("lightmapTexture")
    DynamicTexture nyxel$lightmap();
}
