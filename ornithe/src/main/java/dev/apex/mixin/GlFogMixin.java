package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.terrain.Fog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlFogMixin {
    @Inject(method = "fogDensity(F)V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogDensity(float v, CallbackInfo ci) {
        Fog.density(v);
    }

    @Inject(method = "fogStart(F)V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogStart(float v, CallbackInfo ci) {
        Fog.start(v);
    }

    @Inject(method = "fogEnd(F)V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogEnd(float v, CallbackInfo ci) {
        Fog.end(v);
    }

    @Inject(method = "fogMode(I)V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogMode(int v, CallbackInfo ci) {
        Fog.mode(v);
    }

    @Inject(method = "enableFog()V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogOn(CallbackInfo ci) {
        Fog.enable(true);
    }

    @Inject(method = "disableFog()V", at = @At("HEAD"), require = 0)
    private static void nyxel$fogOff(CallbackInfo ci) {
        Fog.enable(false);
    }
}
