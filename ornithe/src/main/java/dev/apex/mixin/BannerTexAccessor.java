package dev.apex.mixin;

import net.minecraft.block.entity.BannerBlockEntity;
import net.minecraft.client.render.block.entity.BannerRenderer;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BannerRenderer.class)
public interface BannerTexAccessor {
    @Invoker("getTexture")
    Identifier apex$texture(BannerBlockEntity banner);
}
