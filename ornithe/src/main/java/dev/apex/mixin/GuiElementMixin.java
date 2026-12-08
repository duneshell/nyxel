package dev.apex.mixin;

import dev.apex.misc.GuiEngine;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuiElement.class, priority = 500)
public abstract class GuiElementMixin {
    @Shadow protected float drawOffset;

    @Inject(method = "fill(IIIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$fill(int i, int j, int k, int l, int m, CallbackInfo ci) {
        if (GuiEngine.fill(i, j, k, l, m)) {
            ci.cancel();
        }
    }

    @Inject(method = "fillGradient(IIIIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$gradient(int i, int j, int k, int l, int m, int n, CallbackInfo ci) {
        if (GuiEngine.gradient(i, j, k, l, m, n, this.drawOffset)) {
            ci.cancel();
        }
    }

    @Inject(method = "drawTexture(IIIIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$tex(int i, int j, int k, int l, int m, int n, CallbackInfo ci) {
        final float f = 0.00390625F;
        if (GuiEngine.quad(
                i + 0,
                j + 0,
                i + m,
                j + n,
                this.drawOffset,
                (k + 0) * f,
                (l + 0) * f,
                (k + m) * f,
                (l + n) * f)) {
            ci.cancel();
        }
    }

    @Inject(method = "drawTexture(FFIIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$texf(float f, float g, int i, int j, int k, int l, CallbackInfo ci) {
        final float h = 0.00390625F;
        if (GuiEngine.quad(
                f + 0.0F,
                g + 0.0F,
                f + k,
                g + l,
                this.drawOffset,
                (i + 0) * h,
                (j + 0) * h,
                (i + k) * h,
                (j + l) * h)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "drawSprite(IILnet/minecraft/client/render/texture/TextureAtlasSprite;II)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$sprite(int i, int j, TextureAtlasSprite s, int k, int l, CallbackInfo ci) {
        if (GuiEngine.quad(
                i + 0,
                j + 0,
                i + k,
                j + l,
                this.drawOffset,
                s.getUMin(),
                s.getVMin(),
                s.getUMax(),
                s.getVMax())) {
            ci.cancel();
        }
    }

    @Inject(method = "drawTexture(IIFFIIFF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$texScaled(
            int i, int j, float f, float g, int k, int l, float h, float m, CallbackInfo ci) {
        final float n = 1.0F / h, o = 1.0F / m;
        if (GuiEngine.quad(i, j, i + k, j + l, 0.0F, f * n, g * o, (f + k) * n, (g + l) * o)) {
            ci.cancel();
        }
    }

    @Inject(method = "drawTexture(IIFFIIIIFF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$texRegion(
            int i,
            int j,
            float f,
            float g,
            int k,
            int l,
            int m,
            int n,
            float h,
            float o,
            CallbackInfo ci) {
        final float p = 1.0F / h, q = 1.0F / o;
        if (GuiEngine.quad(i, j, i + m, j + n, 0.0F, f * p, g * q, (f + k) * p, (g + l) * q)) {
            ci.cancel();
        }
    }
}
