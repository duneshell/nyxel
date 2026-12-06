package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.CameraMatrices;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.FloatBuffer;

@Mixin(Camera.class)
public abstract class CameraReadbackMixin {
    @Redirect(method = "setup", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;getFloat(ILjava/nio/FloatBuffer;)V"), require = 0)
    private static void nyxel$keep(int pname, FloatBuffer buf) {
        CameraMatrices.read(pname, buf);
        CameraMatrices.captured(pname, buf);
    }

    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glGetInteger(ILjava/nio/IntBuffer;)V",
            remap = false), require = 0)
    private static void nyxel$viewport(int pname, java.nio.IntBuffer buf) {
        CameraMatrices.viewport(pname, buf);
    }
}
