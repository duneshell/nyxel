package dev.apex.mixin;

import net.minecraft.client.render.world.GlListRenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GlListRenderChunk.class)
public abstract class GlListRenderChunkMixin {
    @Redirect(
            method = "<init>",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/MemoryTracker;getLists(I)I"))
    private int apex$noLists(int count) {
        return 0;
    }

    @Redirect(
            method = "releaseBuffers",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/platform/MemoryTracker;releaseLists(II)V"))
    private void apex$noRelease(int list, int count) {}
}
