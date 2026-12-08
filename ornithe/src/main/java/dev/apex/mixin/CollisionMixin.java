package dev.apex.mixin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.state.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = World.class, priority = 900)
public abstract class CollisionMixin {
    @Unique private boolean apex$collidables;

    @Unique
    private static boolean apex$mayCollide(Entity e) {
        return e instanceof BoatEntity
                || e instanceof MinecartEntity
                || !e.getClass().getName().startsWith("net.minecraft.");
    }

    @Inject(method = "onEntityAdded(Lnet/minecraft/entity/Entity;)V", at = @At("HEAD"), require = 0)
    private void apex$track(Entity e, CallbackInfo ci) {
        if (!this.apex$collidables && apex$mayCollide(e)) {
            this.apex$collidables = true;
        }
    }

    @Inject(
            method =
                    "getCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$collisions(Entity entity, Box box, CallbackInfoReturnable<List<Box>> cir) {
        final World world = (World) (Object) this;
        if (!world.isClient) {
            return;
        }
        final List<Box> list = new ArrayList<>();
        final int x0 = MathHelper.floor(box.minX);
        final int x1 = MathHelper.floor(box.maxX + 1.0);
        final int y0 = MathHelper.floor(box.minY);
        final int y1 = MathHelper.floor(box.maxY + 1.0);
        final int z0 = MathHelper.floor(box.minZ);
        final int z1 = MathHelper.floor(box.maxZ + 1.0);
        final WorldBorder border = world.getWorldBorder();
        final boolean wasOutside = entity.isOutsideWorldBorder();
        final boolean inside = world.isWithinBorder(border, entity);
        final BlockPos.Mutable pos = new BlockPos.Mutable();

        boolean testBorder = true;
        if (inside && x0 < x1 && z0 < z1) {
            testBorder =
                    !(border.contains(pos.set(x0, 64, z0))
                            && border.contains(pos.set(x1 - 1, 64, z1 - 1)));
        }

        boolean scanned = false;
        int cx = Integer.MIN_VALUE;
        int cz = Integer.MIN_VALUE;
        boolean loaded = false;
        WorldChunk chunk = null;

        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                final int px = x >> 4;
                final int pz = z >> 4;
                if (px != cx || pz != cz) {
                    cx = px;
                    cz = pz;
                    loaded = world.isChunkLoaded(pos.set(x, 64, z));
                    chunk = loaded ? world.getChunkAt(px, pz) : null;
                }
                if (!loaded) {
                    continue;
                }
                scanned = true;
                final boolean outsideBorder =
                        testBorder && inside && !border.contains(pos.set(x, 64, z));
                for (int y = y0 - 1; y < y1; y++) {
                    pos.set(x, y, z);
                    if (outsideBorder) {
                        Blocks.STONE.addCollisions(
                                world, pos, Blocks.STONE.defaultState(), box, list, entity);
                        continue;
                    }
                    if (y < 0 || y > 255) {
                        continue;
                    }
                    final BlockState state = chunk.getBlockState(pos);
                    final Block block = state.getBlock();
                    if (block == Blocks.AIR) {
                        continue;
                    }
                    block.addCollisions(world, pos, state, box, list, entity);
                }
            }
        }

        if (scanned) {
            if (wasOutside && inside) {
                entity.setOutsideWorldBorder(false);
            } else if (!wasOutside && !inside) {
                entity.setOutsideWorldBorder(true);
            }
        }

        if ((this.apex$collidables || apex$mayCollide(entity))
                && !(entity instanceof net.minecraft.entity.FallingBlockEntity)) {
            final double d = 0.25;
            final List<Entity> others = world.getEntities(entity, box.expand(d, d, d));
            for (int i = 0; i < others.size(); i++) {
                final Entity other = others.get(i);
                Box shape = other.getCollisionShape();
                if (shape != null && shape.intersects(box)) {
                    list.add(shape);
                }
                shape = entity.getCollisionAgainstShape(other);
                if (shape != null && shape.intersects(box)) {
                    list.add(shape);
                }
            }
        }
        cir.setReturnValue(list);
    }
}
