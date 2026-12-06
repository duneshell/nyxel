package dev.apex.mixin;

import net.minecraft.client.render.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlas.class)
public interface ShadowAtlasAccessor {
    @Accessor("animatedSprites")
    java.util.List<net.minecraft.client.render.texture.TextureAtlasSprite> nyxel$animated();
}
