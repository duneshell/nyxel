package dev.apex.mixin;

import net.minecraft.client.world.chunk.ClientChunkCache;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ClientChunkCache.class)
public interface ChunkListAccessor {
    @Accessor("chunks")
    List<WorldChunk> apex$chunks();
}
