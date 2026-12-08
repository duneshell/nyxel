package dev.apex.cull;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;

final class Snapshot {
    Entity[] ents = new Entity[256];
    double[] entBox = new double[256 * 6];
    int entCount;

    BlockEntity[] tiles = new BlockEntity[256];
    double[] tileBox = new double[256 * 6];
    int tileCount;

    long stamp;
    int tick;

    void clear() {
        for (int i = 0; i < this.entCount; i++) {
            this.ents[i] = null;
        }
        for (int i = 0; i < this.tileCount; i++) {
            this.tiles[i] = null;
        }
        this.entCount = 0;
        this.tileCount = 0;
    }

    void addEntity(Entity e, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (this.entCount == this.ents.length) {
            this.ents = java.util.Arrays.copyOf(this.ents, this.entCount * 2);
            this.entBox = java.util.Arrays.copyOf(this.entBox, this.entCount * 12);
        }
        int o = this.entCount * 6;
        this.entBox[o] = x0;
        this.entBox[o + 1] = y0;
        this.entBox[o + 2] = z0;
        this.entBox[o + 3] = x1;
        this.entBox[o + 4] = y1;
        this.entBox[o + 5] = z1;
        this.ents[this.entCount++] = e;
    }

    void addTile(BlockEntity t, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (this.tileCount == this.tiles.length) {
            this.tiles = java.util.Arrays.copyOf(this.tiles, this.tileCount * 2);
            this.tileBox = java.util.Arrays.copyOf(this.tileBox, this.tileCount * 12);
        }
        int o = this.tileCount * 6;
        this.tileBox[o] = x0;
        this.tileBox[o + 1] = y0;
        this.tileBox[o + 2] = z0;
        this.tileBox[o + 3] = x1;
        this.tileBox[o + 4] = y1;
        this.tileBox[o + 5] = z1;
        this.tiles[this.tileCount++] = t;
    }
}
