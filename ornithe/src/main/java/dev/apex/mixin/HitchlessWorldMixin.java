package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apex.misc.Hitchless;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class HitchlessWorldMixin {
    @Inject(method = "render(IFJ)V", require = 0, at = @At("HEAD"))
    private void nyxel$pass(int pass, float tickDelta, long nanos, CallbackInfo ci) {
        Hitchless.tickDelta(tickDelta);
        dev.apex.mc.Renderer.preFrame();
        dev.apex.misc.Overscan.begin();
        dev.apex.mc.FramePasses.settleScreen();
    }

    @Inject(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/Frustum;getInstance()Lnet/minecraft/client/render/FrustumData;"))
    private void nyxel$early(int pass, float tickDelta, long nanos, CallbackInfo ci) {
        dev.apex.mc.Renderer.early(
                net.minecraft.client.Minecraft.getInstance().getCamera(), tickDelta);
    }

    @Inject(method = "render(IFJ)V", require = 0, at = @At("RETURN"))
    private void nyxel$passEnd(int pass, float tickDelta, long nanos, CallbackInfo ci) {
        dev.apex.misc.Overscan.end();
    }

    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GlStateManager;clear(I)V"))
    private void nyxel$beforeHand(int mask, Operation<Void> op) {
        if (mask == 256) {
            Hitchless.worldBeforeHand();
            dev.apex.misc.Overscan.end(false);
        }
        op.call(mask);
    }
}
