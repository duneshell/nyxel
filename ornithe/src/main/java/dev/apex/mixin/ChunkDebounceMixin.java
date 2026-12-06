package dev.apex.mixin;

import dev.apex.ApexConfig;
import dev.apex.misc.ChunkDebounce;
import net.minecraft.client.render.world.ChunkRenderDispatcher;
import net.minecraft.client.render.world.RenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkRenderDispatcher.class)
public abstract class ChunkDebounceMixin {
    @Inject(method = "rebuildAsync", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$debounce(RenderChunk rc, CallbackInfoReturnable<Boolean> cir) {
        if (ChunkDebounce.absorb(rc)) {
            cir.setReturnValue(true);
        }
    }
}
