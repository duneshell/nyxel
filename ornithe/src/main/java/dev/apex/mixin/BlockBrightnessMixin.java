package dev.apex.mixin;

import net.minecraft.client.render.block.BlockModelRenderer;
import net.minecraft.client.resource.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockModelRenderer.class)
public abstract class BlockBrightnessMixin {
    @Inject(
            method = "render(Lnet/minecraft/client/resource/model/BakedModel;FFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$legion(
            BakedModel model, float f, float g, float h, float i, CallbackInfo ci) {
        if (model != null
                && dev.apex.misc.Legion.on()
                && dev.apex.misc.Legion.blockQueue(model, f, g, h, i)) {
            ci.cancel();
        }
    }
}
