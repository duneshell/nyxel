package dev.apex.misc;

public interface ChunkDonor {
    Object[] apex$sections();

    byte[] apex$biomes();

    int[] apex$heightMap();

    int[] apex$precipitation();

    int apex$lowest();

    boolean apex$terrainPopulated();

    boolean apex$lightPopulated();
}
