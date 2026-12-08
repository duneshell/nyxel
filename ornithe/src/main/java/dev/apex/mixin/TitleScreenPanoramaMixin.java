package dev.apex.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TitleScreen.class)
public abstract class TitleScreenPanoramaMixin {
    @Unique private static RenderTarget apex$pano;

    @Redirect(
            method = "drawBackground(IIF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;unbindWrite()V"),
            require = 0)
    private void apex$panoTarget(RenderTarget main) {
        if (GLX.useFbo()) {
            try {
                if (apex$pano == null) {
                    apex$pano = new RenderTarget(256, 256, true);
                    apex$pano.setFilterMode(9729);
                }
                apex$pano.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
                apex$pano.clear();
                apex$pano.bindWrite(true);
                return;
            } catch (Throwable t) {
                apex$pano = null;
            }
        }
        main.unbindWrite();
    }
}
