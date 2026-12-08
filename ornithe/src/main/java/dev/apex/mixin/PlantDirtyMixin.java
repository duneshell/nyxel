package dev.apex.mixin;

import dev.apex.misc.BlockQuiet;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldRenderer.class, priority = 2000)
public abstract class PlantDirtyMixin {
    @Shadow
    protected abstract void markDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ);

    @Inject(
            method = "onBlockChanged(Lnet/minecraft/util/math/BlockPos;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$narrow(BlockPos pos, CallbackInfo ci) {
        if (BlockQuiet.narrow) {
            this.markDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
            ci.cancel();
        }
    }
}
