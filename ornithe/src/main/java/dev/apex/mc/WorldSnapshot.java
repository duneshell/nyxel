package dev.apex.mc;

import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkNibbleStorage;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;
import net.minecraft.world.gen.WorldGeneratorType;

public final class WorldSnapshot implements WorldView {
    static final int N = 20, B = 2, CELLS = N * N * N;
    private static final ConcurrentLinkedQueue<WorldSnapshot> POOL = new ConcurrentLinkedQueue<>();
    private static final int POOL_MAX = 96;
    private static final byte[] HAS_BE = new byte[65536];

    final char[] blocks = new char[CELLS];
    final byte[] sky = new byte[CELLS / 2], blockLight = new byte[CELLS / 2];
    final byte[] biome = new byte[N * N];
    private int ox, oy, oz;
    private boolean dark;
    private WorldGeneratorType generator;
    private final PosList<BlockEntity> bes = new PosList<>();
    int beBlocks;

    private WorldSnapshot() {}

    static WorldSnapshot acquire() {
        final WorldSnapshot s = POOL.poll();
        return s != null ? s : new WorldSnapshot();
    }

    public void release() {
        this.bes.clear();
        this.generator = null;
        if (POOL.size() < POOL_MAX) {
            POOL.add(this);
        }
    }

    void fill(World world, WorldChunk[] chunks, int cx, int sy, int cz, boolean scanBlockEntities) {
        this.ox = cx * 16;
        this.oy = sy * 16;
        this.oz = cz * 16;
        this.dark = world.dimension.isDark();
        this.generator = world.getGeneratorType();
        for (int dy = -B; dy < 16 + B; dy++) {
            final int yy = this.oy + dy;
            final int rowY = (dy + B) * N;
            if (yy < 0 || yy >= 256) {
                for (int dz = 0; dz < N; dz++) {
                    final int row = (rowY + dz) * N;
                    Arrays.fill(this.blocks, row, row + N, (char) 0);
                    Arrays.fill(this.sky, row >> 1, (row >> 1) + N / 2, (byte) 0xFF);
                    Arrays.fill(this.blockLight, row >> 1, (row >> 1) + N / 2, (byte) 0);
                }
                continue;
            }
            final int si = yy >> 4, ly = yy & 15;
            for (int dz = -B; dz < 16 + B; dz++) {
                final int czo = dz < 0 ? 0 : dz >= 16 ? 2 : 1, lz = dz & 15;
                final int row = (rowY + dz + B) * N;
                for (int part = 0; part < 3; part++) {
                    final WorldChunk c = chunks[czo * 3 + part];
                    final int x0 = part == 0 ? 0 : part == 1 ? B : B + 16,
                            len = part == 1 ? 16 : B,
                            lx = part == 0 ? 14 : 0;
                    final WorldChunkSection sec =
                            c == null || si >= c.getSections().length ? null : c.getSections()[si];
                    final int at = row + x0;
                    if (sec == null) {
                        Arrays.fill(this.blocks, at, at + len, (char) 0);
                        Arrays.fill(this.blockLight, at >> 1, (at >> 1) + (len >> 1), (byte) 0);
                        if (c == null) {
                            Arrays.fill(this.sky, at >> 1, (at >> 1) + (len >> 1), (byte) 0xFF);
                        } else {
                            final int[] hm = c.getHeightMap();
                            for (int k = 0; k < len; k++) {
                                setNibble(
                                        this.sky,
                                        at + k,
                                        !this.dark && yy >= hm[lz << 4 | (lx + k)] ? 15 : 0);
                            }
                        }
                        continue;
                    }
                    final int src = ly << 8 | lz << 4 | lx;
                    System.arraycopy(sec.getBlockStates(), src, this.blocks, at, len);
                    System.arraycopy(
                            sec.getBlockLightStorage().getData(),
                            src >> 1,
                            this.blockLight,
                            at >> 1,
                            len >> 1);
                    final ChunkNibbleStorage sl = sec.getSkyLightStorage();
                    if (sl == null) {
                        Arrays.fill(this.sky, at >> 1, (at >> 1) + (len >> 1), (byte) 0);
                    } else {
                        System.arraycopy(sl.getData(), src >> 1, this.sky, at >> 1, len >> 1);
                    }
                }
            }
        }
        for (int dz = -B; dz < 16 + B; dz++) {
            final int czo = dz < 0 ? 0 : dz >= 16 ? 2 : 1, lz = dz & 15, row = (dz + B) * N;
            for (int part = 0; part < 3; part++) {
                final WorldChunk c = chunks[czo * 3 + part];
                final int x0 = part == 0 ? 0 : part == 1 ? B : B + 16,
                        len = part == 1 ? 16 : B,
                        lx = part == 0 ? 14 : 0;
                if (c == null) {
                    for (int k = 0; k < len; k++) {
                        this.biome[row + x0 + k] =
                                (byte)
                                        world.getBiome(
                                                        new BlockPos(
                                                                this.ox - B + x0 + k,
                                                                0,
                                                                this.oz + dz))
                                                .id;
                    }
                } else {
                    System.arraycopy(c.getBiomes(), lz << 4 | lx, this.biome, row + x0, len);
                }
            }
        }
        for (int i = 0; i < this.biome.length; i++) {
            if (this.biome[i] == -1) {
                this.biome[i] =
                        (byte)
                                world.getBiome(
                                                new BlockPos(
                                                        this.ox - B + i % N,
                                                        0,
                                                        this.oz - B + i / N))
                                        .id;
            }
        }
        this.bes.clear();
        this.beBlocks = 0;
        if (scanBlockEntities) {
            final WorldChunk centre = chunks[4];
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    final int row = ((y + B) * N + z + B) * N + B;
                    for (int x = 0; x < 16; x++) {
                        final char id = this.blocks[row + x];
                        if (id != 0 && hasBlockEntity(id)) {
                            this.beBlocks++;
                            final BlockEntity be =
                                    centre.getBlockEntity(
                                            new BlockPos(this.ox + x, this.oy + y, this.oz + z),
                                            WorldChunk.BlockEntityCreationType.IMMEDIATE);
                            if (be != null) {
                                this.bes.add(row + x, be);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void setNibble(byte[] a, int i, int v) {
        final int b = i >> 1;
        a[b] = (byte) ((i & 1) == 0 ? a[b] & 0xF0 | v : a[b] & 0x0F | v << 4);
    }

    private static int nibble(byte[] a, int i) {
        return a[i >> 1] >> ((i & 1) << 2) & 15;
    }

    private static boolean hasBlockEntity(char id) {
        byte f = HAS_BE[id];
        if (f == 0) {
            final BlockState s = Block.STATE_REGISTRY.get(id);
            f = (byte) (s != null && s.getBlock().hasBlockEntity() ? 2 : 1);
            HAS_BE[id] = f;
        }
        return f == 2;
    }

    int blockEntityCount() {
        return this.bes.size();
    }

    BlockEntity blockEntityAt(int i) {
        return this.bes.get(i);
    }

    private int index(BlockPos pos) {
        final int x = pos.getX() - this.ox + B,
                y = pos.getY() - this.oy + B,
                z = pos.getZ() - this.oz + B;
        if ((x | y | z) < 0 || x >= N || y >= N || z >= N) {
            return -1;
        }
        return (y * N + z) * N + x;
    }

    public BlockState stateAt(int lx, int ly, int lz) {
        final char id = this.blocks[((ly + B) * N + lz + B) * N + lx + B];
        return id == 0 ? null : Block.STATE_REGISTRY.get(id);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        final int y = pos.getY();
        if (y >= 0 && y < 256) {
            final int i = index(pos);
            if (i >= 0) {
                final BlockState s = Block.STATE_REGISTRY.get(this.blocks[i]);
                if (s != null) {
                    return s;
                }
            }
        }
        return Blocks.AIR.defaultState();
    }

    @Override
    public boolean isAir(BlockPos pos) {
        return this.getBlockState(pos).getBlock().getMaterial() == Material.AIR;
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        final int i = index(pos);
        for (int k = 0; i >= 0 && k < this.bes.size(); k++) {
            if (this.bes.cell(k) == i) {
                return this.bes.get(k);
            }
        }
        return null;
    }

    @Override
    public Biome getBiome(BlockPos pos) {
        final int x = Math.max(0, Math.min(N - 1, pos.getX() - this.ox + B));
        final int z = Math.max(0, Math.min(N - 1, pos.getZ() - this.oz + B));
        final Biome b = Biome.byId(this.biome[z * N + x] & 0xFF);
        return b == null ? Biome.PLAINS : b;
    }

    private int light(boolean skyLight, BlockPos pos) {
        final int y = pos.getY();
        if (y < 0 || y >= 256) {
            return skyLight ? 15 : 0;
        }
        final int x = Math.max(0, Math.min(N - 1, pos.getX() - this.ox + B)),
                z = Math.max(0, Math.min(N - 1, pos.getZ() - this.oz + B));
        final int yy = Math.max(0, Math.min(N - 1, y - this.oy + B));
        return nibble(skyLight ? this.sky : this.blockLight, (yy * N + z) * N + x);
    }

    private int brightness(boolean skyLight, BlockPos pos) {
        if (skyLight && this.dark) {
            return 0;
        }
        final int y = pos.getY();
        if (y >= 0 && y < 256) {
            if (this.getBlockState(pos).getBlock().usesNeighborLight()) {
                int best = 0;
                for (final Direction d : Direction.values()) {
                    final int l = this.light(skyLight, pos.offset(d));
                    if (l > best) {
                        best = l;
                    }
                    if (best >= 15) {
                        return best;
                    }
                }
                return best;
            }
            return this.light(skyLight, pos);
        }
        return skyLight ? 15 : 0;
    }

    @Override
    public int getLightColor(BlockPos pos, int minBlockLight) {
        final int s = this.brightness(true, pos);
        int b = this.brightness(false, pos);
        if (b < minBlockLight) {
            b = minBlockLight;
        }
        return s << 20 | b << 4;
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public int getDirectSignal(BlockPos pos, Direction dir) {
        final BlockState s = this.getBlockState(pos);
        return s.getBlock().getDirectSignal(this, pos, s, dir);
    }

    @Override
    public WorldGeneratorType getGeneratorType() {
        return this.generator;
    }
}
