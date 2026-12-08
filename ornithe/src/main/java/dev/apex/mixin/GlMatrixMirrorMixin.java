package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.MatrixMirror;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlMatrixMirrorMixin {
    @Inject(method = "matrixMode(I)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmMode(int m, CallbackInfo ci) {
        MatrixMirror.matrixMode(m);
    }

    @Inject(method = "loadIdentity()V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmIdentity(CallbackInfo ci) {
        MatrixMirror.loadIdentity();
    }

    @Inject(method = "pushMatrix()V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmPush(CallbackInfo ci) {
        MatrixMirror.push();
    }

    @Inject(method = "popMatrix()V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmPop(CallbackInfo ci) {
        MatrixMirror.pop();
    }

    @Inject(method = "translatef(FFF)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmTranslate(float x, float y, float z, CallbackInfo ci) {
        MatrixMirror.translate(x, y, z, true);
    }

    @Inject(method = "translated(DDD)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmTranslateD(double x, double y, double z, CallbackInfo ci) {
        MatrixMirror.translate((float) x, (float) y, (float) z, false);
    }

    @Inject(method = "scalef(FFF)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmScale(float x, float y, float z, CallbackInfo ci) {
        MatrixMirror.scale(x, y, z, true);
    }

    @Inject(method = "scaled(DDD)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmScaleD(double x, double y, double z, CallbackInfo ci) {
        MatrixMirror.scale((float) x, (float) y, (float) z, false);
    }

    @Inject(method = "rotatef(FFFF)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmRotate(float a, float x, float y, float z, CallbackInfo ci) {
        MatrixMirror.rotate(a, x, y, z);
    }

    @Inject(method = "multMatrix(Ljava/nio/FloatBuffer;)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmMult(java.nio.FloatBuffer f, CallbackInfo ci) {
        MatrixMirror.mult(f);
    }

    @Inject(method = "ortho(DDDDDD)V", at = @At("HEAD"), require = 0)
    private static void nyxel$mmOrtho(
            double l, double r, double b, double t, double n, double f, CallbackInfo ci) {
        MatrixMirror.ortho(l, r, b, t, n, f);
    }
}
