package dev.apex.mixin;

import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.metadata.AnimationMetadata;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlasSprite.class)
public interface ShadowSpriteAccessor {
    @Accessor("frames")
    java.util.List<int[][]> nyxel$frames();

    @Accessor("x")
    int nyxel$x();

    @Accessor("y")
    int nyxel$y();

    @Accessor("frameIndex")
    int nyxel$frameIndex();

    @Accessor("frameTicks")
    int nyxel$frameTicks();

    @Accessor("animation")
    AnimationMetadata nyxel$animation();
}
