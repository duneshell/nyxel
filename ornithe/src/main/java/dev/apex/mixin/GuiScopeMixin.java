package dev.apex.mixin;

import dev.apex.misc.GuiEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GuiScopeMixin {
    @Inject(
            method = "render(FJ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;render(F)V"),
            require = 0)
    private void apex$hudBegin(float f, long l, CallbackInfo ci) {
        GuiEngine.begin(null);
    }

    @Inject(
            method = "render(FJ)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/gui/GameGui;render(F)V",
                            shift = At.Shift.AFTER),
            require = 0)
    private void apex$hudEnd(float f, long l, CallbackInfo ci) {
        GuiEngine.end();
    }

    @Inject(
            method = "render(FJ)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/gui/screen/Screen;render(IIF)V"),
            require = 0)
    private void apex$screenBegin(float f, long l, CallbackInfo ci) {
        dev.apex.misc.EntityWarm.draw();
        GuiEngine.begin(Minecraft.getInstance().screen);
    }

    @Inject(
            method = "render(FJ)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/gui/screen/Screen;render(IIF)V",
                            shift = At.Shift.AFTER),
            require = 0)
    private void apex$screenEnd(float f, long l, CallbackInfo ci) {
        GuiEngine.end();
    }
}
