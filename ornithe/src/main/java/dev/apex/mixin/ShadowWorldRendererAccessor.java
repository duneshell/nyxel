package dev.apex.mixin;

import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldRenderer.class)
public interface ShadowWorldRendererAccessor {
    @Accessor("miningProgress")
    java.util.Map<Integer, net.minecraft.client.render.world.BlockMiningProgress> nyxel$mining();

    @Accessor("miningProgressTextures")
    net.minecraft.client.render.texture.TextureAtlasSprite[] nyxel$cracks();
}
