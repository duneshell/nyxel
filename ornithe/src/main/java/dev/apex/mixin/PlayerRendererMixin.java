package dev.apex.mixin;

import dev.apex.ApexConfig;
import dev.apex.misc.OverlayHider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {
    @Shadow
    public abstract PlayerModel getModel();

    @Inject(method = "setModelStatus(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;)V", at = @At("TAIL"))
    private void apex$overlayLod(ClientPlayerEntity player, CallbackInfo ci) {
        Entity view = Minecraft.getInstance().getCamera();
        if (view == null || view == player) {
            return;
        }
        double dx = player.x - view.x, dy = player.y - view.y, dz = player.z - view.z;
        double lim = ApexConfig.playerOverlayLodDistance;
        if (dx * dx + dy * dy + dz * dz > lim * lim) {
            ((OverlayHider) this.getModel()).apex$hideOverlay();
        }
    }
}
