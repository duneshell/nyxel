package dev.apex.mixin;

import dev.apex.misc.LegionState;
import dev.apex.misc.TexParams;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GameRenderer.class, priority = 1800)
public abstract class LightmapParamMixin {
    @Redirect(
            method = "enableLightMap",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL11;glTexParameteri(III)V",
                            remap = false))
    private void apex$param(int target, int pname, int value) {
        if (target == 3553 && LegionState.unit == 1) {
            TexParams.set(LegionState.boundU[1], target, pname, value);
        } else {
            org.lwjgl.opengl.GL11.glTexParameteri(target, pname, value);
        }
    }
}
