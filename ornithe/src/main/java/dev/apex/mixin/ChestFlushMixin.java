package dev.apex.mixin;

import dev.apex.misc.ChestBatch;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldRenderer.class, priority = 500)
public abstract class ChestFlushMixin {
    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void apex$chestBegin(CallbackInfo ci) {
        ChestBatch.begin();
        dev.apex.misc.BeBatch.begin();
        dev.apex.misc.Decor.begin();
        dev.apex.misc.Legion.begin();
    }

    @Inject(
            method = "renderEntities",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/world/WorldRenderer;setupMiningProgressState()V"),
            require = 0)
    private void apex$chestFlush(CallbackInfo ci) {
        ChestBatch.flush();
        dev.apex.misc.BeBatch.flush();
        dev.apex.misc.Decor.flush();
        dev.apex.misc.Legion.flush();
    }

    @Inject(method = "renderEntities", at = @At("RETURN"))
    private void apex$chestEnd(CallbackInfo ci) {
        ChestBatch.end();
        dev.apex.misc.BeBatch.end();
        dev.apex.misc.Decor.end();
        dev.apex.misc.Legion.end();
    }
}
