package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.block.Blocks;
import net.minecraft.block.state.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, priority = 900)
public abstract class EntityTouchMixin {
    @Shadow
    public World world;

    @Shadow
    public abstract Box getShape();

    @Inject(method = "checkBlockCollisions()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$touch(CallbackInfo ci) {
        final World w = this.world;
        if ((w == null) || !w.isClient) {
            return;
        }
        final Box s = this.getShape();
        final BlockPos lo = new BlockPos(s.minX + 0.001, s.minY + 0.001, s.minZ + 0.001);
        final BlockPos hi = new BlockPos(s.maxX - 0.001, s.maxY - 0.001, s.maxZ - 0.001);
        ci.cancel();
        if (!w.isAreaLoaded(lo, hi)) {
            return;
        }
        final Entity self = (Entity) (Object) this;
        final BlockPos.Mutable probe = new BlockPos.Mutable();
        int cx = Integer.MIN_VALUE;
        int cz = Integer.MIN_VALUE;
        WorldChunk chunk = null;
        for (int x = lo.getX(); x <= hi.getX(); x++) {
            for (int y = lo.getY(); y <= hi.getY(); y++) {
                for (int z = lo.getZ(); z <= hi.getZ(); z++) {
                    if (y < 0 || y > 255) {
                        continue;
                    }
                    if ((x >> 4) != cx || (z >> 4) != cz) {
                        cx = x >> 4;
                        cz = z >> 4;
                        chunk = w.getChunkAt(cx, cz);
                    }
                    final BlockState state = chunk.getBlockState(probe.set(x, y, z));
                    if (state.getBlock() == Blocks.AIR) {
                        continue;
                    }
                    final BlockPos at = new BlockPos(x, y, z);
                    state.getBlock().onEntityCollision(w, at, state, self);
                }
            }
        }
    }
}
