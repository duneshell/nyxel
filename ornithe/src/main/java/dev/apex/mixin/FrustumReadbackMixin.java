package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.CameraMatrices;
import net.minecraft.client.render.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.FloatBuffer;

@Mixin(Frustum.class)
public abstract class FrustumReadbackMixin {
    @Redirect(method = "compute", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;getFloat(ILjava/nio/FloatBuffer;)V"), require = 0)
    private void nyxel$reuse(int pname, FloatBuffer buf) {
        if (!CameraMatrices.supply(pname, buf)) {
            GlStateManager.getFloat(pname, buf);
        }
    }
}
