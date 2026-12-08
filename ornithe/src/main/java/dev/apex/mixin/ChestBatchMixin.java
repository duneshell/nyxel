package dev.apex.mixin;

import dev.apex.misc.ChestBatch;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockEntityRenderDispatcher.class, priority = 500)
public abstract class ChestBatchMixin {
    @Shadow public double cameraX;
    @Shadow public double cameraY;
    @Shadow public double cameraZ;
    @Shadow public World world;

    @Inject(
            method = "render(Lnet/minecraft/block/entity/BlockEntity;FI)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$chest(BlockEntity te, float partialTicks, int destroyStage, CallbackInfo ci) {
        if (destroyStage < 0
                && (ChestBatch.enqueue(
                                te,
                                partialTicks,
                                this.world,
                                this.cameraX,
                                this.cameraY,
                                this.cameraZ)
                        || dev.apex.misc.BeBatch.enqueue(
                                te,
                                partialTicks,
                                this.world,
                                this.cameraX,
                                this.cameraY,
                                this.cameraZ))) {
            ci.cancel();
        } else {
            dev.apex.misc.Quiet.flag(3);
        }
    }
}
