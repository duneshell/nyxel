package dev.apex.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.lwjgl.util.glu.Project", remap = false)
public abstract class PylonProjectMixin {
    @Inject(method = "gluPerspective(FFFF)V", at = @At("HEAD"), remap = false, require = 0)
    private static void nyxel$perspective(
            float fovy, float aspect, float zNear, float zFar, CallbackInfo ci) {
        dev.apex.misc.MatrixMirror.perspective(fovy, aspect, zNear, zFar);
    }
}
