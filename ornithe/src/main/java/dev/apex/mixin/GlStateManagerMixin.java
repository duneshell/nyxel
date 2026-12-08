package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.font.FontBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Inject(method = "color4f(FFFF)V", at = @At("HEAD"))
    private static void apex$color4(float r, float g, float b, float a, CallbackInfo ci) {
        FontBatch.r = r;
        FontBatch.g = g;
        FontBatch.b = b;
        FontBatch.a = a;
    }

    @Inject(method = "color3f(FFF)V", at = @At("HEAD"))
    private static void apex$color3(float r, float g, float b, CallbackInfo ci) {
        FontBatch.r = r;
        FontBatch.g = g;
        FontBatch.b = b;
        FontBatch.a = 1.0F;
    }

    @Inject(method = "genTextures", at = @At("HEAD"), require = 0)
    private static void apex$newTexture(
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
        dev.apex.misc.StillCache.abort();
    }

    @Inject(method = "clearColor", at = @At("HEAD"))
    private static void apex$reset(CallbackInfo ci) {
        FontBatch.r = 1.0F;
        FontBatch.g = 1.0F;
        FontBatch.b = 1.0F;
        FontBatch.a = 1.0F;
    }

    @Inject(method = "blendFunc(II)V", at = @At("HEAD"), cancellable = true)
    private static void nyxel$offBlend(int src, int dst, CallbackInfo ci) {
        if (dev.apex.misc.Hitchless.offscreen) {
            ci.cancel();
            GlStateManager.blendFuncSeparate(src, dst, 1, 771);
        }
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(
            method = "blendFuncSeparate(IIII)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 2)
    private static int nyxel$offSrcA(int v) {
        return dev.apex.misc.Hitchless.offscreen ? 1 : v;
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(
            method = "blendFuncSeparate(IIII)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 3)
    private static int nyxel$offDstA(int v) {
        return dev.apex.misc.Hitchless.offscreen ? 771 : v;
    }
}
