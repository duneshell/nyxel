package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.GuiEngine;
import dev.apex.misc.HudHold;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GameGui.class, priority = 500)
public abstract class HudHoldMixin extends GuiElement {
    @Shadow
    public abstract void render(float f);

    @Shadow
    private void renderVignette(float f, Window window) {}

    @Shadow
    protected boolean hasCrosshair() {
        return false;
    }

    @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$hudHold(float f, CallbackInfo ci) {
        if (HudHold.inside || !HudHold.usable()) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        final boolean scoped = GuiEngine.active();
        if (scoped) {
            GuiEngine.end();
        }
        try {
            if (HudHold.due()) {
                HudHold.beginCapture();
                if (HudHold.inside) {
                    try {
                        if (scoped) {
                            GuiEngine.begin(null);
                        }
                        this.render(f);
                        if (scoped) {
                            GuiEngine.end();
                        }
                    } finally {
                        HudHold.endCapture();
                    }
                }
            }
            if (!dev.apex.mc.FramePasses.hudValid()) {
                return;
            }
            final Window window = new Window(mc);
            mc.gameRenderer.setupGuiState();
            GlStateManager.enableBlend();
            if (Minecraft.isFancyGraphicsEnabled()) {
                this.renderVignette(mc.player.getBrightness(f), window);
            } else {
                GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            }
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            mc.getTextureManager().bind(ICONS_LOCATION);
            GlStateManager.enableBlend();
            if (this.hasCrosshair()) {
                GlStateManager.blendFuncSeparate(775, 769, 1, 0);
                GlStateManager.enableAlphaTest();
                this.drawTexture(
                        window.getWidth() / 2 - 7, window.getHeight() / 2 - 7, 0, 0, 16, 16);
            }
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            HudHold.paste(window.getWidth(), window.getHeight());
            ci.cancel();
        } finally {
            if (scoped) {
                GuiEngine.begin(null);
            }
        }
    }

    @Inject(
            method = "renderVignette(FLnet/minecraft/client/render/Window;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$noVignette(float f, Window window, CallbackInfo ci) {
        if (HudHold.inside) {
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            ci.cancel();
        }
    }

    @Inject(method = "hasCrosshair()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$noCrosshair(CallbackInfoReturnable<Boolean> cir) {
        if (HudHold.inside) {
            cir.setReturnValue(false);
        }
    }
}
