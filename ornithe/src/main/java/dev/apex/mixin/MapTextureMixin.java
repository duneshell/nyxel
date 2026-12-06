package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.world.map.SavedMapData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.render.MapRenderer$Texture", priority = 2000)
public abstract class MapTextureMixin {
    @Shadow
    @org.spongepowered.asm.mixin.Final
    private SavedMapData mapData;

    private byte[] apex$last;

    @Inject(method = "updateTexture()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$skip(CallbackInfo ci) {
        final byte[] now = this.mapData.colors;
        final byte[] last = this.apex$last;
        if (last != null && java.util.Arrays.equals(last, now)) {
            ci.cancel();
            return;
        }
        final int f = dev.apex.misc.PlayerLod.frame();
        if (f != apex$frame) {
            apex$frame = f;
            apex$budget = dev.apex.misc.Cadence.budget(2);
        }
        if (apex$budget <= 0) {
            ci.cancel();
            return;
        }
        apex$budget--;
        this.apex$last = now.clone();
    }

    private static int apex$frame, apex$budget;
}
