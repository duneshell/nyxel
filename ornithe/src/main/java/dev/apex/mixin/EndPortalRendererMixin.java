package dev.apex.mixin;

import dev.apex.misc.EndPortalBatch;
import net.minecraft.block.entity.EndPortalBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.EndPortalRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EndPortalRenderer.class)
public abstract class EndPortalRendererMixin extends BlockEntityRenderer<EndPortalBlockEntity> {
    @Inject(
            method = "render(Lnet/minecraft/block/entity/EndPortalBlockEntity;DDDFI)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$portal(
            EndPortalBlockEntity be,
            double d,
            double e,
            double f,
            float pt,
            int stage,
            CallbackInfo ci) {
        if (this.dispatcher == null) {
            return;
        }
        if (EndPortalBatch.add(
                (float) this.dispatcher.cameraX,
                (float) this.dispatcher.cameraY,
                (float) this.dispatcher.cameraZ,
                d,
                e,
                f)) {
            ci.cancel();
        }
    }
}
