package dev.apex.mixin;

import dev.apex.misc.TexturePredecode;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.manager.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureManager.class)
public abstract class TextureManagerMixin {
    @org.spongepowered.asm.mixin.Shadow
    private java.util.Map<
                    net.minecraft.resource.Identifier, net.minecraft.client.render.texture.Texture>
            textures;

    @Inject(
            method = "reload(Lnet/minecraft/client/resource/manager/ResourceManager;)V",
            at = @At("HEAD"),
            require = 0)
    private void apex$prime(ResourceManager rm, CallbackInfo ci) {
        final java.util.List<net.minecraft.resource.Identifier> ids = new java.util.ArrayList<>();
        for (java.util.Map.Entry<
                        net.minecraft.resource.Identifier,
                        net.minecraft.client.render.texture.Texture>
                e : this.textures.entrySet()) {
            if (e.getValue().getClass()
                    == net.minecraft.client.render.texture.SimpleTexture.class) {
                ids.add(e.getKey());
            }
        }
        dev.apex.misc.ReloadBoost.prefetch(ids, rm);
    }

    @Inject(
            method = "reload(Lnet/minecraft/client/resource/manager/ResourceManager;)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$reloaded(ResourceManager rm, CallbackInfo ci) {
        TexturePredecode.restart((TextureManager) (Object) this, rm);
    }
}
