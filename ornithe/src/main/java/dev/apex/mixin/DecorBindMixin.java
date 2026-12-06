package dev.apex.mixin;

import dev.apex.misc.Decor;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureManager.class)
public abstract class DecorBindMixin {
    @Inject(method = "bind(Lnet/minecraft/resource/Identifier;)V", at = @At("HEAD"), require = 0)
    private void apex$bind(Identifier id, CallbackInfo ci) {
        if (Decor.grab && Decor.grabbed == null) {
            Decor.grabbed = id;
        }
    }
}
