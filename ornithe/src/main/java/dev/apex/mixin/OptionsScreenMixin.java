package dev.apex.mixin;

import dev.apex.ui.NyxelScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.options.OptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin {
    @Inject(
            method = "buttonClicked(Lnet/minecraft/client/gui/widget/ButtonWidget;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$openVideo(ButtonWidget button, CallbackInfo ci) {
        if (button.active && button.id == 101) {
            Minecraft.getInstance().openScreen(new NyxelScreen((Screen) (Object) this));
            ci.cancel();
        }
    }
}
