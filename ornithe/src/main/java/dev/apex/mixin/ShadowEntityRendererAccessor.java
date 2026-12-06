package dev.apex.mixin;

import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityRenderer.class)
public interface ShadowEntityRendererAccessor {
    @Accessor("shadowSize")
    float nyxel$shadowSize();

    @Accessor("shadowDarkness")
    float nyxel$shadowDarkness();

    @Accessor("SHADOW_LOCATION")
    static net.minecraft.resource.Identifier nyxel$shadowTexture() {
        throw new AssertionError();
    }
}
