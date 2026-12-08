package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.LegionState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GlStateManager.class, priority = 1700)
public abstract class LegionStateMixin {
    @Inject(method = "bindTexture(I)V", at = @At("HEAD"), require = 0)
    private static void apex$lBind(int id, CallbackInfo ci) {
        LegionState.bind(id);
    }

    @Inject(method = "activeTexture(I)V", at = @At("HEAD"), require = 0)
    private static void apex$lUnit(int t, CallbackInfo ci) {
        LegionState.activeTexture(t);
    }

    @Inject(method = "enableTexture()V", at = @At("HEAD"), require = 0)
    private static void apex$lTexOn(CallbackInfo ci) {
        LegionState.texture(true);
    }

    @Inject(method = "disableTexture()V", at = @At("HEAD"), require = 0)
    private static void apex$lTexOff(CallbackInfo ci) {
        LegionState.texture(false);
    }

    @Inject(method = "enableBlend()V", at = @At("HEAD"), require = 0)
    private static void apex$lBlendOn(CallbackInfo ci) {
        LegionState.blend = true;
    }

    @Inject(method = "disableBlend()V", at = @At("HEAD"), require = 0)
    private static void apex$lBlendOff(CallbackInfo ci) {
        LegionState.blend = false;
    }

    @Inject(method = "enableLighting()V", at = @At("HEAD"), require = 0)
    private static void apex$lLitOn(CallbackInfo ci) {
        LegionState.lighting = true;
    }

    @Inject(method = "disableLighting()V", at = @At("HEAD"), require = 0)
    private static void apex$lLitOff(CallbackInfo ci) {
        LegionState.lighting = false;
    }

    @Inject(method = "enableCull()V", at = @At("HEAD"), require = 0)
    private static void apex$lCullOn(CallbackInfo ci) {
        LegionState.cull = true;
    }

    @Inject(method = "disableCull()V", at = @At("HEAD"), require = 0)
    private static void apex$lCullOff(CallbackInfo ci) {
        LegionState.cull = false;
    }

    @Inject(method = "color4f(FFFF)V", at = @At("HEAD"), require = 0)
    private static void apex$lColor(float r, float g, float b, float a, CallbackInfo ci) {
        LegionState.color(r, g, b, a);
    }

    @Inject(method = "color3f(FFF)V", at = @At("HEAD"), require = 0)
    private static void apex$lColor3(float r, float g, float b, CallbackInfo ci) {
        LegionState.color(r, g, b, 1.0F);
    }

    @Inject(method = "resetColor()V", at = @At("HEAD"), require = 0)
    private static void apex$lReset(CallbackInfo ci) {
        LegionState.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Inject(method = "depthFunc(I)V", at = @At("HEAD"), require = 0)
    private static void apex$lDepthFunc(int f, CallbackInfo ci) {
        LegionState.depthFunc = f;
    }

    @Inject(method = "depthMask(Z)V", at = @At("HEAD"), require = 0)
    private static void apex$lDepthMask(boolean m, CallbackInfo ci) {
        LegionState.depthMask = m;
    }

    @Inject(
            method = "blendFunc(II)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL11;glBlendFunc(II)V",
                            remap = false))
    private static void apex$lBlendFunc(int s, int d, CallbackInfo ci) {
        LegionState.blendFunc(s, d);
    }

    @Inject(method = "enableAlphaTest()V", at = @At("HEAD"), require = 0)
    private static void apex$lAlphaOn(CallbackInfo ci) {
        LegionState.alpha = true;
    }

    @Inject(method = "disableAlphaTest()V", at = @At("HEAD"), require = 0)
    private static void apex$lAlphaOff(CallbackInfo ci) {
        LegionState.alpha = false;
    }

    @Inject(method = "pushLightingAttributes()V", at = @At("HEAD"), require = 0)
    private static void apex$lPushAttrib(CallbackInfo ci) {
        LegionState.pushAttrib();
    }

    @Inject(method = "popAttributes()V", at = @At("HEAD"), require = 0)
    private static void apex$lPopAttrib(CallbackInfo ci) {
        LegionState.popAttrib();
    }

    @Inject(method = "deleteTexture(I)V", at = @At("HEAD"), require = 0)
    private static void apex$lDelete(int id, CallbackInfo ci) {
        if (LegionState.tex0 == id) {
            LegionState.tex0 = 0;
        }
        dev.apex.misc.Legion.forget(id);
        dev.apex.misc.TexParams.forget();
    }
}
