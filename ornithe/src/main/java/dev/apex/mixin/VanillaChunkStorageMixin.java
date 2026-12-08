package dev.apex.mixin;

import net.minecraft.client.render.world.RenderChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(RenderChunkStorage.class)
public abstract class VanillaChunkStorageMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static int nyxel$smallInit(int distance) {
        return Math.min(distance, 1);
    }

    @ModifyVariable(
            method = "setViewDistance(I)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0,
            require = 0)
    private int nyxel$smallDistance(int distance) {
        return Math.min(distance, 1);
    }
}
