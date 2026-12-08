package dev.apex.mixin;

import com.mojang.blaze3d.platform.Lighting;
import dev.apex.misc.LightCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Lighting.class, priority = 1800)
public abstract class LightingCacheMixin {
    @Redirect(
            method = "turnOn()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL11;glLight(IILjava/nio/FloatBuffer;)V",
                            remap = false))
    private static void apex$light(int light, int pname, java.nio.FloatBuffer b) {
        LightCache.light(light, pname, b);
    }

    @Redirect(
            method = "turnOn()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lorg/lwjgl/opengl/GL11;glLightModel(ILjava/nio/FloatBuffer;)V",
                            remap = false))
    private static void apex$model(int pname, java.nio.FloatBuffer b) {
        LightCache.model(pname, b);
    }

    @Redirect(
            method = "turnOn()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/platform/GlStateManager;colorMaterial(II)V"))
    private static void apex$material(int face, int mode) {
        if (!LightCache.colorMaterialSame(face, mode)) {
            com.mojang.blaze3d.platform.GlStateManager.colorMaterial(face, mode);
            LightCache.colorMaterialSet(face, mode);
        }
    }
}
