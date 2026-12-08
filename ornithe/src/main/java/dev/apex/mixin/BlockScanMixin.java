package dev.apex.mixin;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.LiquidBlock;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = World.class, priority = 900)
public abstract class BlockScanMixin {
    @Shadow
    private boolean isAreaLoaded(int x0, int y0, int z0, int x1, int y1, int z1, boolean flag) {
        throw new AssertionError();
    }

    @Inject(
            method = "containsFireSource(Lnet/minecraft/util/math/Box;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$fire(Box box, CallbackInfoReturnable<Boolean> cir) {
        final World world = (World) (Object) this;
        if (!world.isClient) {
            return;
        }
        final int x0 = MathHelper.floor(box.minX);
        final int x1 = MathHelper.floor(box.maxX + 1.0);
        final int y0 = MathHelper.floor(box.minY);
        final int y1 = MathHelper.floor(box.maxY + 1.0);
        final int z0 = MathHelper.floor(box.minZ);
        final int z1 = MathHelper.floor(box.maxZ + 1.0);
        boolean found = false;
        if (this.isAreaLoaded(x0, y0, z0, x1, y1, z1, true)) {
            final BlockPos.Mutable pos = new BlockPos.Mutable();
            int cx = Integer.MIN_VALUE;
            int cz = Integer.MIN_VALUE;
            WorldChunk chunk = null;
            scan:
            for (int x = x0; x < x1; x++) {
                for (int z = z0; z < z1; z++) {
                    if ((x >> 4) != cx || (z >> 4) != cz) {
                        cx = x >> 4;
                        cz = z >> 4;
                        chunk = world.getChunkAt(cx, cz);
                    }
                    for (int y = y0; y < y1; y++) {
                        if (y < 0 || y > 255) {
                            continue;
                        }
                        final Block block = chunk.getBlockState(pos.set(x, y, z)).getBlock();
                        if (block == Blocks.FIRE
                                || block == Blocks.FLOWING_LAVA
                                || block == Blocks.LAVA) {
                            found = true;
                            break scan;
                        }
                    }
                }
            }
        }
        cir.setReturnValue(found);
    }

    @Inject(
            method =
                    "containsMaterial(Lnet/minecraft/util/math/Box;Lnet/minecraft/block/material/Material;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$material(Box box, Material material, CallbackInfoReturnable<Boolean> cir) {
        final World world = (World) (Object) this;
        if ((!world.isClient) || material == Material.AIR) {
            return;
        }
        final int x0 = MathHelper.floor(box.minX);
        final int x1 = MathHelper.floor(box.maxX + 1.0);
        final int y0 = MathHelper.floor(box.minY);
        final int y1 = MathHelper.floor(box.maxY + 1.0);
        final int z0 = MathHelper.floor(box.minZ);
        final int z1 = MathHelper.floor(box.maxZ + 1.0);
        final BlockPos.Mutable pos = new BlockPos.Mutable();
        int cx = Integer.MIN_VALUE;
        int cz = Integer.MIN_VALUE;
        WorldChunk chunk = null;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                if ((x >> 4) != cx || (z >> 4) != cz) {
                    cx = x >> 4;
                    cz = z >> 4;
                    chunk = world.getChunkAt(cx, cz);
                }
                for (int y = y0; y < y1; y++) {
                    if (y < 0 || y > 255) {
                        continue;
                    }
                    final Block block = chunk.getBlockState(pos.set(x, y, z)).getBlock();
                    if (block != Blocks.AIR && block.getMaterial() == material) {
                        cir.setReturnValue(true);
                        return;
                    }
                }
            }
        }
        cir.setReturnValue(false);
    }

    @Inject(
            method =
                    "applyLiquidDrag(Lnet/minecraft/util/math/Box;Lnet/minecraft/block/material/Material;Lnet/minecraft/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$drag(
            Box box, Material material, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        final World world = (World) (Object) this;
        if ((!world.isClient) || material == Material.AIR) {
            return;
        }
        final int x0 = MathHelper.floor(box.minX);
        final int x1 = MathHelper.floor(box.maxX + 1.0);
        final int y0 = MathHelper.floor(box.minY);
        final int y1 = MathHelper.floor(box.maxY + 1.0);
        final int z0 = MathHelper.floor(box.minZ);
        final int z1 = MathHelper.floor(box.maxZ + 1.0);
        if (!this.isAreaLoaded(x0, y0, z0, x1, y1, z1, true)) {
            cir.setReturnValue(false);
            return;
        }
        boolean touched = false;
        Vec3d push = new Vec3d(0.0, 0.0, 0.0);
        final BlockPos.Mutable pos = new BlockPos.Mutable();
        int cx = Integer.MIN_VALUE;
        int cz = Integer.MIN_VALUE;
        WorldChunk chunk = null;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                if ((x >> 4) != cx || (z >> 4) != cz) {
                    cx = x >> 4;
                    cz = z >> 4;
                    chunk = world.getChunkAt(cx, cz);
                }
                for (int y = y0; y < y1; y++) {
                    if (y < 0 || y > 255) {
                        continue;
                    }
                    pos.set(x, y, z);
                    final BlockState state = chunk.getBlockState(pos);
                    final Block block = state.getBlock();
                    if (block == Blocks.AIR || block.getMaterial() != material) {
                        continue;
                    }
                    final double surface =
                            y + 1 - LiquidBlock.getHeightLoss(state.get(LiquidBlock.LEVEL));
                    if (y1 >= surface) {
                        touched = true;
                        push = block.applyMaterialDrag(world, pos, entity, push);
                    }
                }
            }
        }
        if (push.length() > 0.0 && entity.hasLiquidCollision()) {
            push = push.normalize();
            final double strength = 0.014;
            entity.velocityX = entity.velocityX + push.x * strength;
            entity.velocityY = entity.velocityY + push.y * strength;
            entity.velocityZ = entity.velocityZ + push.z * strength;
        }
        cir.setReturnValue(touched);
    }
}
