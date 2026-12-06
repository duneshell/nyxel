package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.model.ModelBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GlStateManager.class, priority = 2000)
public abstract class GlMatrixBatchMixin {
    @Inject(method = "pushMatrix()V", at = @At("HEAD"), cancellable = true)
    private static void apex$push(CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.push();
            ci.cancel();
        }
    }

    @Inject(method = "popMatrix()V", at = @At("HEAD"), cancellable = true)
    private static void apex$pop(CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.pop();
            ci.cancel();
        }
    }

    @Inject(method = "translatef(FFF)V", at = @At("HEAD"), cancellable = true)
    private static void apex$translate(float x, float y, float z, CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.translate(x, y, z);
            ci.cancel();
        }
    }

    @Inject(method = "rotatef(FFFF)V", at = @At("HEAD"), cancellable = true)
    private static void apex$rotate(float a, float x, float y, float z, CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.rotate(a, x, y, z);
            ci.cancel();
        }
    }

    @Inject(method = "scalef(FFF)V", at = @At("HEAD"), cancellable = true)
    private static void apex$scale(float x, float y, float z, CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.scale(x, y, z);
            ci.cancel();
        }
    }

    @Inject(method = "enableCull()V", at = @At("HEAD"))
    private static void apex$cullOn(CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.flushPending();
        }
    }

    @Inject(method = "disableCull()V", at = @At("HEAD"))
    private static void apex$cullOff(CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.flushPending();
        }
    }

    @Inject(method = "cullFace(I)V", at = @At("HEAD"))
    private static void apex$cullFace(int mode, CallbackInfo ci) {
        if (ModelBatch.active()) {
            ModelBatch.flushPending();
        }
    }
}
