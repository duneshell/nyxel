package dev.apex.mixin;

import dev.apex.misc.BlockQuiet;
import net.minecraft.block.state.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = World.class, priority = 2000)
public abstract class QuietBlockMixin {
    @Shadow @org.spongepowered.asm.mixin.Final public boolean isClient;

    @Shadow
    public abstract BlockState getBlockState(BlockPos pos);

    private static BlockState apex$prev;

    @Inject(
            method =
                    "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;I)Z",
            at = @At("HEAD"),
            require = 0)
    private void apex$head(
            BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<Boolean> cir) {
        apex$prev = this.isClient ? this.getBlockState(pos) : null;
    }

    @Redirect(
            method =
                    "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;I)Z",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/World;notifyBlockChanged(Lnet/minecraft/util/math/BlockPos;)V"),
            require = 0)
    private void apex$notify(World self, BlockPos pos) {
        final BlockState old = apex$prev;
        apex$prev = null;
        if (old != null) {
            final BlockState now = self.getBlockState(pos);
            if (BlockQuiet.invisible(old, now, self, pos)) {
                return;
            }
            if (BlockQuiet.local(old, now)) {
                BlockQuiet.narrow = true;
                try {
                    self.notifyBlockChanged(pos);
                } finally {
                    BlockQuiet.narrow = false;
                }
                return;
            }
        }
        self.notifyBlockChanged(pos);
    }
}
