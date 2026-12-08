package dev.apex.mixin;

import dev.apex.misc.NameCache;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntity.class)
public abstract class PlayerNameMixin {
    @Inject(
            method = "getDisplayName()Lnet/minecraft/text/Text;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$nameGet(CallbackInfoReturnable<Text> cir) {
        if (NameCache.inLabel) {
            Text t = NameCache.get(this);
            if (t != null) {
                cir.setReturnValue(t);
            }
        }
    }

    @Inject(method = "getDisplayName()Lnet/minecraft/text/Text;", at = @At("RETURN"), require = 0)
    private void apex$namePut(CallbackInfoReturnable<Text> cir) {
        if (NameCache.inLabel) {
            NameCache.put(this, cir.getReturnValue());
        }
    }
}
