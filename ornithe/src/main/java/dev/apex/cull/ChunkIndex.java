package dev.apex.cull;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Loaded chunks by position, written by the client thread and read by the cull thread, so that
 * thread never touches vanilla's unsynchronised chunk map. Not GL.
 */
public final class ChunkIndex<C> {
    public static final ChunkIndex<net.minecraft.world.chunk.WorldChunk> LOADED =
            new ChunkIndex<>();

    private final ConcurrentHashMap<Long, C> map = new ConcurrentHashMap<>();

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public void put(int x, int z, C c) {
        map.put(key(x, z), c);
    }

    public void remove(int x, int z) {
        map.remove(key(x, z));
    }

    public C get(int x, int z) {
        return map.get(key(x, z));
    }

    public void clear() {
        map.clear();
    }
}
