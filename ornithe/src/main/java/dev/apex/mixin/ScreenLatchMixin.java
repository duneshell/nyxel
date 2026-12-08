package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apex.misc.Hitchless;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Screen.class)
public abstract class ScreenLatchMixin {
    @WrapOperation(
            method = "render(IIF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/widget/ButtonWidget;render(Lnet/minecraft/client/Minecraft;II)V"))
    private void nyxel$button(ButtonWidget b, Minecraft mc, int mx, int my, Operation<Void> op) {
        if (!Hitchless.button((Screen) (Object) this, b, () -> op.call(b, mc, b.x + 1, b.y + 1))) {
            op.call(b, mc, mx, my);
            return;
        }
        op.call(b, mc, -100000, -100000);
        final ButtonHoverAccessor a = (ButtonHoverAccessor) b;
        a.nyxel$setHovered(
                b.visible
                        && mx >= b.x
                        && my >= b.y
                        && mx < b.x + a.nyxel$width()
                        && my < b.y + a.nyxel$height());
    }

    @WrapOperation(
            method = "handleKeyboard()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/gui/screen/Screen;keyPressed(CI)V"))
    private void nyxel$keyRead(Screen self, char c, int key, Operation<Void> op) {
        Hitchless.keyRead(c, key);
        op.call(self, c, key);
    }
}
