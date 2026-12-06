package dev.apex.mixin;

import dev.apex.ApexConfig;
import dev.apex.mc.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class CameraEffectsMixin {
    @Shadow
    private Minecraft minecraft;
    @Shadow
    private float fov;
    @Shadow
    private float lastFov;
    @Shadow
    private float fogRed;
    @Shadow
    private float fogGreen;
    @Shadow
    private float fogBlue;

    @Inject(method = "tickFov", at = @At("RETURN"), require = 0)
    private void apex$staticFov(CallbackInfo ci) {
        if (!ApexConfig.dynamicFov) {
            this.fov = 1.0F;
            this.lastFov = 1.0F;
        }
    }

    @Inject(method = "applyHurtCam", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$hurtCamera(float tickDelta, CallbackInfo ci) {
        if (ApexConfig.hurtCamera) {
            return;
        }
        final Entity e = this.minecraft.getCamera();
        if (e instanceof LivingEntity && ((LivingEntity) e).getHealth() <= 0.0F) {
            return;
        }
        ci.cancel();
    }

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void apex$fogColor(float distance, CallbackInfo ci) {
        Renderer.fogColor(this.fogRed, this.fogGreen, this.fogBlue);
    }
}
