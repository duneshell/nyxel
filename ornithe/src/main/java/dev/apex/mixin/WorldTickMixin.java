package dev.apex.mixin;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(World.class)
public abstract class WorldTickMixin {
    @Unique
    private int apex$calls;

    @Inject(method = "purgeTickingChunks()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$throttle(CallbackInfo ci) {
        if (!((Object) this instanceof ClientWorld)) {
            return;
        }
        if ((apex$calls++ & 3) != 0) {
            ci.cancel();
        }
    }
}
