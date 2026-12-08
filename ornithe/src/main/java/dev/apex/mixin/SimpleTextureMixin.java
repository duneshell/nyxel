package dev.apex.mixin;

import dev.apex.misc.TexturePredecode;
import net.minecraft.client.render.texture.SimpleTexture;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SimpleTexture.class)
public abstract class SimpleTextureMixin {
    @Shadow protected Identifier location;

    @Inject(
            method = "load(Lnet/minecraft/client/resource/manager/ResourceManager;)V",
            at = @At("HEAD"),
            require = 0)
    private void apex$loadBegin(ResourceManager rm, CallbackInfo ci) {
        TexturePredecode.begin(this.location.toString());
    }

    @Inject(
            method = "load(Lnet/minecraft/client/resource/manager/ResourceManager;)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$loadEnd(ResourceManager rm, CallbackInfo ci) {
        TexturePredecode.end();
    }
}
