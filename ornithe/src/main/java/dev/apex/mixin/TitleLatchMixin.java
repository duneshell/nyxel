package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apex.misc.Hitchless;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TitleScreen.class)
public abstract class TitleLatchMixin {
    @WrapOperation(
            method = "render(IIF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 1,
                            target =
                                    "Lnet/minecraft/client/gui/screen/TitleScreen;fillGradient(IIIIII)V"))
    private void nyxel$background(
            TitleScreen self, int x0, int y0, int x1, int y1, int c0, int c1, Operation<Void> op) {
        op.call(self, x0, y0, x1, y1, c0, c1);
        Hitchless.panoramaBackground();
    }
}
