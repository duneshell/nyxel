package dev.apex.mixin;

import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldChunk.class)
public interface ChunkEntitiesAccessor {
    @Accessor("hasEntities")
    boolean apex$hasEntities();
}
