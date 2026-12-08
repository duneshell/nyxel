package dev.apex.mixin;

import dev.apex.misc.FastLayers;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.CapeLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CapeLayer.class, priority = 2000)
public abstract class CapeLayerMixin {
    @Shadow @org.spongepowered.asm.mixin.Final private PlayerRenderer parent;

    @Inject(
            method =
                    "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;FFFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$cape(
            ClientPlayerEntity p,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float l,
            CallbackInfo ci) {
        FastLayers.cape(this.parent, p, h);
        ci.cancel();
    }
}
