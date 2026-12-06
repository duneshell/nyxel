package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerEntity.class)
public abstract class SpectatorCacheMixin {
    @Unique
    private int apex$specStamp;
    @Unique
    private boolean apex$spec;

    @Inject(method = "isSpectator()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$specGet(CallbackInfoReturnable<Boolean> cir) {
        if ((apex$specStamp != 0)
                && apex$specStamp == ((net.minecraft.entity.Entity) (Object) this).time + 1) {
            cir.setReturnValue(apex$spec);
        }
    }

    @Inject(method = "isSpectator()Z", at = @At("RETURN"), require = 0)
    private void apex$specPut(CallbackInfoReturnable<Boolean> cir) {
        apex$spec = cir.getReturnValueZ();
        apex$specStamp = ((net.minecraft.entity.Entity) (Object) this).time + 1;
    }
}
