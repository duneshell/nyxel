package dev.apex.mc;

import dev.apex.mixin.ChunkEntitiesAccessor;
import dev.apex.mixin.ChunkListAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.world.chunk.ClientChunkCache;
import net.minecraft.entity.Entity;
import net.minecraft.world.chunk.WorldChunk;

public final class Entities {
    public static int epoch;

    private final ArrayList<Entity> list = new ArrayList<>();
    private ClientWorld world;
    private int seen = -1;

    public List<Entity> of(ClientWorld w) {
        if (this.world == w && this.seen == epoch) {
            return this.list;
        }
        this.list.clear();
        if (w.getChunkSource() instanceof ClientChunkCache) {
            for (final WorldChunk chunk : ((ChunkListAccessor) w.getChunkSource()).apex$chunks()) {
                if (((ChunkEntitiesAccessor) chunk).apex$hasEntities()) {
                    for (final net.minecraft.util.TypeInstanceMultiMap<Entity> map :
                            chunk.getEntities()) {
                        map.forEach(this.list::add);
                    }
                }
            }
        } else {
            w.entities.forEach(this.list::add);
        }
        this.world = w;
        this.seen = epoch;
        return this.list;
    }
}
