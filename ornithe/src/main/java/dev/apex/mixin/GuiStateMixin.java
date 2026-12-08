package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.GuiEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GlStateManager.class, priority = 1800)
public abstract class GuiStateMixin {
    @Inject(method = "enableBlend()V", at = @At("HEAD"), require = 0)
    private static void apex$blendOn(CallbackInfo ci) {
        GuiEngine.blend(true);
    }

    @Inject(method = "disableBlend()V", at = @At("HEAD"), require = 0)
    private static void apex$blendOff(CallbackInfo ci) {
        GuiEngine.blend(false);
    }

    @Inject(method = "blendFunc(II)V", at = @At("HEAD"), require = 0)
    private static void apex$func(int s, int d, CallbackInfo ci) {
        GuiEngine.func(s, d, s, d);
    }

    @Inject(method = "blendFuncSeparate(IIII)V", at = @At("HEAD"), require = 0)
    private static void apex$funcSep(int s, int d, int sa, int da, CallbackInfo ci) {
        GuiEngine.func(s, d, sa, da);
    }

    @Inject(method = "enableAlphaTest()V", at = @At("HEAD"), require = 0)
    private static void apex$alphaOn(CallbackInfo ci) {
        GuiEngine.alpha(true);
    }

    @Inject(method = "disableAlphaTest()V", at = @At("HEAD"), require = 0)
    private static void apex$alphaOff(CallbackInfo ci) {
        GuiEngine.alpha(false);
    }

    @Inject(method = "enableTexture()V", at = @At("HEAD"), require = 0)
    private static void apex$texOn(CallbackInfo ci) {
        GuiEngine.texOn(true);
    }

    @Inject(method = "disableTexture()V", at = @At("HEAD"), require = 0)
    private static void apex$texOff(CallbackInfo ci) {
        GuiEngine.texOn(false);
    }

    @Inject(method = "bindTexture(I)V", at = @At("HEAD"), require = 0)
    private static void apex$bind(int id, CallbackInfo ci) {
        GuiEngine.bind(id);
    }

    @Inject(method = "activeTexture(I)V", at = @At("HEAD"), require = 0)
    private static void apex$unit(int t, CallbackInfo ci) {
        GuiEngine.activeTexture(t);
    }

    @Inject(method = "matrixMode(I)V", at = @At("HEAD"), require = 0)
    private static void apex$mode(int m, CallbackInfo ci) {
        GuiEngine.matrixMode(m);
    }

    @Inject(
            method = {"pushMatrix()V", "popMatrix()V", "loadIdentity()V"},
            at = @At("HEAD"),
            require = 0)
    private static void apex$m0(CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(
            method = {"translatef(FFF)V", "scalef(FFF)V"},
            at = @At("HEAD"),
            require = 0)
    private static void apex$m1(float a, float b, float c, CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(
            method = {"translated(DDD)V", "scaled(DDD)V"},
            at = @At("HEAD"),
            require = 0)
    private static void apex$m2(double a, double b, double c, CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(method = "rotatef(FFFF)V", at = @At("HEAD"), require = 0)
    private static void apex$m3(float a, float b, float c, float d, CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(method = "multMatrix(Ljava/nio/FloatBuffer;)V", at = @At("HEAD"), require = 0)
    private static void apex$m4(java.nio.FloatBuffer f, CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(method = "ortho(DDDDDD)V", at = @At("HEAD"), require = 0)
    private static void apex$m5(
            double a, double b, double c, double d, double e, double f, CallbackInfo ci) {
        GuiEngine.dirty();
    }

    @Inject(
            method = {
                "pushLightingAttributes()V",
                "popAttributes()V",
                "enableLighting()V",
                "disableLighting()V",
                "enableColorMaterial()V",
                "disableColorMaterial()V",
                "disableDepthTest()V",
                "enableDepthTest()V",
                "enableFog()V",
                "disableFog()V",
                "enableCull()V",
                "disableCull()V",
                "enablePolygonOffset()V",
                "disablePolygonOffset()V",
                "enableColorLogicOp()V",
                "disableColorLogicOp()V",
                "enableNormalize()V",
                "disableNormalize()V",
                "enableRescaleNormal()V",
                "disableRescaleNormal()V"
            },
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush0(CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "alphaFunc(IF)V", at = @At("HEAD"), require = 0)
    private static void apex$flush1(int p0, float p1, CallbackInfo ci) {
        GuiEngine.flush();
        dev.apex.misc.LegionState.alphaRef = p1;
    }

    @Inject(
            method = {
                "enableLight(I)V",
                "disableLight(I)V",
                "depthFunc(I)V",
                "fogMode(I)V",
                "cullFace(I)V",
                "logicOp(I)V",
                "deleteTexture(I)V",
                "shadeModel(I)V",
                "clear(I)V",
                "callList(I)V"
            },
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush2(int p0, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "popAttributes()V", at = @At("HEAD"), require = 0)
    private static void apex$lightEpoch(CallbackInfo ci) {
        dev.apex.misc.LightCache.invalidate();
    }

    @Inject(method = "colorMaterial(II)V", at = @At("HEAD"), require = 0)
    private static void apex$flush3(int p0, int p1, CallbackInfo ci) {
        GuiEngine.flush();
        dev.apex.misc.LightCache.colorMaterialChanged();
    }

    @Inject(method = "depthMask(Z)V", at = @At("HEAD"), require = 0)
    private static void apex$flush4(boolean p0, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(
            method = {"fogDensity(F)V", "fogStart(F)V", "fogEnd(F)V"},
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush5(float p0, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "polygonOffset(FF)V", at = @At("HEAD"), require = 0)
    private static void apex$flush6(float p0, float p1, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(
            method = {
                "enableTexGen(Lcom/mojang/blaze3d/platform/GlStateManager$TexGenMode;)V",
                "disableTexGen(Lcom/mojang/blaze3d/platform/GlStateManager$TexGenMode;)V"
            },
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush7(
            com.mojang.blaze3d.platform.GlStateManager.TexGenMode p0, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(
            method = "texGenMode(Lcom/mojang/blaze3d/platform/GlStateManager$TexGenMode;I)V",
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush8(
            com.mojang.blaze3d.platform.GlStateManager.TexGenMode p0, int p1, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(
            method =
                    "texGenParam(Lcom/mojang/blaze3d/platform/GlStateManager$TexGenMode;ILjava/nio/FloatBuffer;)V",
            at = @At("HEAD"),
            require = 0)
    private static void apex$flush9(
            com.mojang.blaze3d.platform.GlStateManager.TexGenMode p0,
            int p1,
            java.nio.FloatBuffer p2,
            CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "viewport(IIII)V", at = @At("HEAD"), require = 0)
    private static void apex$flush10(int p0, int p1, int p2, int p3, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "colorMask(ZZZZ)V", at = @At("HEAD"), require = 0)
    private static void apex$flush11(
            boolean p0, boolean p1, boolean p2, boolean p3, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "clearDepth(D)V", at = @At("HEAD"), require = 0)
    private static void apex$flush12(double p0, CallbackInfo ci) {
        GuiEngine.flush();
    }

    @Inject(method = "getFloat(ILjava/nio/FloatBuffer;)V", at = @At("HEAD"), require = 0)
    private static void apex$flush13(int p0, java.nio.FloatBuffer p1, CallbackInfo ci) {
        GuiEngine.flush();
    }
}
