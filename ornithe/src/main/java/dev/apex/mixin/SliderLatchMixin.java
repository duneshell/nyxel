package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apex.misc.Hitchless;
import net.minecraft.client.gui.widget.OptionSliderWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(OptionSliderWidget.class)
public abstract class SliderLatchMixin {
    @Shadow public boolean dragging;
    @Shadow private net.minecraft.client.options.GameOptions.Option option;

    @WrapOperation(
            method = "renderBackground",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/widget/OptionSliderWidget;drawTexture(IIIIII)V"))
    private void nyxel$knob(
            OptionSliderWidget self, int x, int y, int u, int v, int w, int h, Operation<Void> op) {
        if (!Hitchless.sliderKnob(self, this.dragging, this.option)) {
            op.call(self, x, y, u, v, w, h);
        }
    }
}
