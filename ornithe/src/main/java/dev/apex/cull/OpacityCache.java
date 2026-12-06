package dev.apex.cull;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

final class OpacityCache {
    private static final int SIZE = 1 << 18;
    private static final int MASK = SIZE - 1;

    private final long[] keys = new long[SIZE];
    private final byte[] vals = new byte[SIZE];
    private final int[] stamp = new int[SIZE];
    private int gen = 1;
    private int used;

    World world;

    private long genStart;

    void refresh(World w, long now, long maxAgeNanos) {
        if (w == this.world && this.used < SIZE / 2 && now - this.genStart < maxAgeNanos) {
            return;
        }
        this.world = w;
        this.used = 0;
        this.genStart = now;
        if (++this.gen == Integer.MAX_VALUE) {
            java.util.Arrays.fill(this.stamp, 0);
            this.gen = 1;
        }
    }

    boolean opaque(int x, int y, int z) {
        if (y < 0 || y > 255) {
            return false;
        }
        long key = ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) y;
        int h = (int) ((key * 0x9E3779B97F4A7C15L) >>> 47) & MASK;
        for (int probe = 0; probe < 8; probe++) {
            int s = (h + probe) & MASK;
            if (this.stamp[s] != this.gen) {
                boolean o = this.load(x, y, z);
                if (this.used < SIZE / 2) {
                    this.stamp[s] = this.gen;
                    this.keys[s] = key;
                    this.vals[s] = (byte) (o ? 1 : 0);
                    this.used++;
                }
                return o;
            }
            if (this.keys[s] == key) {
                return this.vals[s] != 0;
            }
        }
        return this.load(x, y, z);
    }

    private boolean load(int x, int y, int z) {
        try {
            WorldChunk chunk = this.world.getChunkAt(x >> 4, z >> 4);
            if (chunk == null) {
                return false;
            }
            Block b = chunk.getBlock(x & 15, y, z & 15);
            return b != null && b.isOpaqueCube();
        } catch (Throwable t) {
            return false;
        }
    }
}
