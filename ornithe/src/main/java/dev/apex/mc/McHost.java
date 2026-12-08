package dev.apex.mc;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apex.misc.AoMath;
import dev.apex.misc.BlockMesh;
import dev.apex.terrain.GpuClasses;
import dev.apex.terrain.Mesh;
import dev.apex.terrain.Terrain;
import java.util.ArrayList;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;

public final class McHost implements Terrain.Host {
    private static final int[] LAYER = new int[BlockLayer.values().length];

    static {
        for (final BlockLayer l : BlockLayer.values()) {
            final String n = l.name();
            LAYER[l.ordinal()] =
                    n.equals("SOLID")
                            ? Mesh.SOLID
                            : n.equals("CUTOUT_MIPPED")
                                    ? Mesh.CUTOUT_MIPPED
                                    : n.equals("CUTOUT") ? Mesh.CUTOUT : Mesh.TRANSLUCENT;
        }
    }

    static int layerOf(BlockLayer l) {
        return LAYER[l.ordinal()];
    }

    private static final Direction[] DIRS = Direction.values();
    private static final int[] FACING = {4, 1, 5, 2, 3, 0};
    private static final java.util.concurrent.ConcurrentHashMap<Block, Boolean> BLOCK_OK =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<
                    Block, java.util.concurrent.ConcurrentHashMap<BakedModel, Integer>>
            CLASSES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Boolean> SIDE_OVERRIDE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean overridesSide(Class<?> type) {
        return SIDE_OVERRIDE.computeIfAbsent(
                type,
                t -> {
                    for (Class<?> c = t; c != null && c != Block.class; c = c.getSuperclass()) {
                        for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                            final Class<?>[] p = m.getParameterTypes();
                            if (m.getReturnType() == boolean.class
                                    && p.length == 3
                                    && p[0] == WorldView.class
                                    && p[1] == BlockPos.class
                                    && p[2] == Direction.class
                                    && !java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                                return Boolean.TRUE;
                            }
                        }
                    }
                    return Boolean.FALSE;
                });
    }

    private static boolean blockOk(Block block) {
        return BLOCK_OK.computeIfAbsent(
                block,
                b -> {
                    try {
                        return b.getRenderType() == 3
                                && b.isFullCube()
                                && b.isOpaqueCube()
                                && LAYER[b.getRenderLayer().ordinal()] == Mesh.SOLID
                                && b.getOffsetType() == Block.OffsetType.NONE
                                && b.getClass().getName().startsWith("net.minecraft.")
                                && BlockMesh.plainLight(b.getClass())
                                && !overridesSide(b.getClass());
                    } catch (Throwable t) {
                        return Boolean.FALSE;
                    }
                });
    }

    private static int classOf(Block block, BakedModel model) {
        final java.util.concurrent.ConcurrentHashMap<BakedModel, Integer> per =
                CLASSES.computeIfAbsent(block, b -> new java.util.concurrent.ConcurrentHashMap<>());
        final Integer known = per.get(model);
        if (known != null) {
            return known;
        }
        int id;
        try {
            id = classify(block, model);
        } catch (Throwable t) {
            id = 0;
        }
        per.put(model, id);
        return id;
    }

    private static int classify(Block block, BakedModel model) {
        if (!model.getQuads().isEmpty()) {
            return 0;
        }
        final int[] tpl = new int[GpuClasses.CLASS_WORDS];
        final boolean smooth = model.useAmbientOcclusion() && block.getLightLevel() == 0;
        final boolean[] bits = new boolean[2];
        boolean any = false;
        for (int d = 0; d < 6; d++) {
            final java.util.List<BakedQuad> list = model.getQuads(DIRS[d]);
            if (list.size() > 2) {
                return 0;
            }
            for (int e = 0; e < list.size(); e++) {
                final BakedQuad q = list.get(e);
                final int[] v = q.getVertices();
                if (v.length != 28
                        || q.getFace().getId() != d
                        || q.hasTint() && q.getTintIndex() != 0) {
                    return 0;
                }
                for (int k = 0; k < 4; k++) {
                    if (dev.apex.terrain.AnimVis.touchesLiquid(
                            Float.intBitsToFloat(v[k * 7 + 4]),
                            Float.intBitsToFloat(v[k * 7 + 5]))) {
                        return 0;
                    }
                }
                AoMath.faceShape(true, v, d, null, bits);
                if (!bits[0] || bits[1]) {
                    return 0;
                }
                for (int k = 0; k < 4; k++) {
                    for (int c = 0; c < 3; c++) {
                        final float f = Float.intBitsToFloat(v[k * 7 + c]);
                        if (f != 0.0F && f != 1.0F) {
                            return 0;
                        }
                    }
                }
                final int at = (d * 2 + e) * GpuClasses.TEMPLATE;
                System.arraycopy(v, 0, tpl, at, 28);
                tpl[at + 28] =
                        GpuClasses.F_PRESENT
                                | (q.hasTint() ? GpuClasses.F_TINT : 0)
                                | (smooth ? GpuClasses.F_SMOOTH : 0);
                any = true;
            }
        }
        return any ? GpuClasses.register(tpl) : 0;
    }

    private static final ThreadLocal<BufferBuilder> TESSELLATOR =
            ThreadLocal.withInitial(() -> new BufferBuilder(8192));

    private final World world;
    private final WorldChunk[] nine = new WorldChunk[9];
    private final BlockPos.Mutable probe = new BlockPos.Mutable();

    public McHost(World world) {
        this.world = world;
    }

    @Override
    public int sectionCount() {
        return 16;
    }

    @Override
    public Object chunk(int cx, int cz) {
        this.probe.set(cx * 16, 64, cz * 16);
        return this.world.isChunkLoaded(this.probe) ? this.world.getChunkAt(cx, cz) : null;
    }

    @Override
    public boolean empty(Object chunk, int sy) {
        final WorldChunk c = (WorldChunk) chunk;
        if (c.isEmpty()) {
            return true;
        }
        final WorldChunkSection[] s = c.getSections();
        return sy >= s.length || s[sy] == null || s[sy].isEmpty();
    }

    @Override
    public Object snapshot(
            Object[] chunks,
            int cx,
            int sy,
            int cz,
            boolean scanBlockEntities,
            ArrayList<Object> blockEntities) {
        for (int i = 0; i < 9; i++) {
            this.nine[i] = (WorldChunk) chunks[i];
        }
        final WorldSnapshot snap = WorldSnapshot.acquire();
        snap.fill(this.world, this.nine, cx, sy, cz, scanBlockEntities);
        java.util.Arrays.fill(this.nine, null);
        for (int i = 0, n = snap.blockEntityCount(); i < n; i++) {
            final BlockEntity be = snap.blockEntityAt(i);
            if (BlockEntityRenderDispatcher.INSTANCE.getRenderer(be) != null) {
                blockEntities.add(be);
            }
        }
        return snap;
    }

    @Override
    public int blockEntityBlocks(Object snapshot) {
        return ((WorldSnapshot) snapshot).beBlocks;
    }

    @Override
    public void release(Object snapshot) {
        ((WorldSnapshot) snapshot).release();
    }

    @Override
    public void viewport(int[] out) {
        final Minecraft mc = Minecraft.getInstance();
        out[0] = mc.width;
        out[1] = mc.height;
    }

    private static final ThreadLocal<boolean[]> MARKS =
            ThreadLocal.withInitial(() -> new boolean[16 * 16 * 16]);
    private static final ThreadLocal<int[]> SAVED = ThreadLocal.withInitial(() -> new int[1]);

    private static final ThreadLocal<FluidMesh> FLUID = ThreadLocal.withInitial(FluidMesh::new);
    private static volatile boolean fluidOff;
    private static final java.util.concurrent.atomic.AtomicInteger FLUID_BLOCKS =
            new java.util.concurrent.atomic.AtomicInteger();

    private static boolean fluid(
            BlockRenderDispatcher dispatcher,
            WorldSnapshot region,
            BufferBuilder tess,
            Block block,
            BlockState state,
            BlockPos.Mutable pos,
            int x,
            int y,
            int z,
            Mesh out,
            int layer) {
        if (fluidOff
                || block.getRenderType() != 1
                || !FluidMesh.eligible(block)
                || GameRenderer.anaglyphEnabled) {
            return false;
        }
        try {
            final FluidMesh f = FLUID.get();
            final int id = FLUID_BLOCKS.incrementAndGet();
            f.mesh(
                    region,
                    (net.minecraft.block.LiquidBlock) block,
                    x,
                    y,
                    z,
                    -((x >> 4) << 4),
                    -((y >> 4) << 4),
                    -((z >> 4) << 4));
            if (id <= 3000 || (id & 63) == 0) {
                tess.begin(org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormat.BLOCK);
                boolean ended = false;
                try {
                    dispatcher.tessellate(state, pos, region, tess);
                    tess.end();
                    ended = true;
                } finally {
                    if (!ended) {
                        SafeDraw.abort(tess::end, tess::clear);
                    }
                }
                final int vc = tess.getVertexCount();
                final java.nio.IntBuffer ib = tess.getBuffer().asIntBuffer();
                boolean same = vc == f.vertices;
                int at = -1;
                for (int i = 0; same && i < vc * FluidMesh.VERT; i++) {
                    if (ib.get(i) != f.out[i]) {
                        same = false;
                        at = i;
                    }
                }
                if (!same) {
                    fluidOff = true;
                    dev.apex.Apex.LOG.warn(
                            "fluid mesher differs from the game's liquid renderer ({} vs {} vertices, first differing word {}): the game's renderer is used from now on",
                            f.vertices,
                            vc,
                            at);
                    out.push(ib, vc, layer);
                    tess.clear();
                    return true;
                }
                tess.clear();
            }
            if (f.vertices > 0) {
                out.push(java.nio.IntBuffer.wrap(f.out), f.vertices, layer);
            }
            return true;
        } catch (Throwable t) {
            fluidOff = true;
            dev.apex.Apex.LOG.warn("fluid mesher switched off: {}", t.toString());
            return false;
        }
    }

    private static void emit(
            BlockRenderDispatcher dispatcher,
            WorldSnapshot region,
            BlockMesh mesh,
            BufferBuilder tess,
            BlockState state,
            BlockPos.Mutable pos,
            int x,
            int y,
            int z,
            Mesh out,
            boolean fastPlants,
            boolean fastMesh) {
        final Block block = state.getBlock();
        final int layer = LAYER[block.getRenderLayer().ordinal()];
        if (fluid(dispatcher, region, tess, block, state, pos, x, y, z, out, layer)) {
            return;
        }
        if (fastPlants && mesh.plants.mesh(dispatcher, block, state, pos, x, y, z, out, layer)) {
            return;
        }
        if (fastMesh && mesh.mesh(dispatcher, state, pos, x, y, z, out, layer)) {
            return;
        }
        tess.begin(org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormat.BLOCK);
        boolean ended = false;
        try {
            dispatcher.tessellate(state, pos, region, tess);
            tess.end();
            ended = true;
        } finally {
            if (!ended) {
                SafeDraw.abort(tess::end, tess::clear);
            }
        }
        out.push(tess.getBuffer().asIntBuffer(), tess.getVertexCount(), layer);
        tess.clear();
    }

    @Override
    public void build(
            Object snapshot,
            int cx,
            int sy,
            int cz,
            Mesh out,
            double camX,
            double camY,
            double camZ) {
        final WorldSnapshot region = (WorldSnapshot) snapshot;
        final int minX = cx * 16, minY = sy * 16, minZ = cz * 16;
        final int maxX = minX + 16, maxY = minY + 16, maxZ = minZ + 16;
        final BlockPos.Mutable pos = new BlockPos.Mutable(minX, minY, minZ);
        final BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderDispatcher();
        FluidMesh.sprites();
        final BlockMesh mesh = BlockMesh.begin(region, minX, minY, minZ);
        final BufferBuilder tess = TESSELLATOR.get();
        final boolean gpu = out.gpuAllowed && !GameRenderer.anaglyphEnabled;
        int[] cells = null, gpuAt = null;
        int gpuN = 0;
        tess.offset(-minX, -minY, -minZ);
        try {
            for (int y = minY; y < maxY; y++) {
                if (Thread.interrupted()) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int z = minZ; z < maxZ; z++) {
                    for (int x = minX; x < maxX; x++) {
                        final BlockState state = region.stateAt(x - minX, y - minY, z - minZ);
                        if (state == null) {
                            continue;
                        }
                        pos.set(x, y, z);
                        final Block block = state.getBlock();
                        if (mesh.enclosed(x - minX, y - minY, z - minZ)) {
                            continue;
                        }
                        if (gpu && blockOk(block)) {
                            final BakedModel gm = dispatcher.getModel(state, region, pos);
                            final int cls = classOf(block, gm);
                            if (cls != 0) {
                                if (cells == null) {
                                    cells = new int[20 * 20 * 20 * 4];
                                }
                                final int ci =
                                        BlockMesh.cellIndex(x - minX, y - minY, z - minZ) * 4;
                                cells[ci + 1] = cls;
                                if (gpuAt == null) {
                                    gpuAt = new int[512];
                                } else if (gpuN == gpuAt.length) {
                                    gpuAt = java.util.Arrays.copyOf(gpuAt, gpuN * 2);
                                }
                                gpuAt[gpuN++] = (y - minY) << 8 | (z - minZ) << 4 | (x - minX);
                                if (GpuClasses.tinted(cls)) {
                                    cells[ci + 3] = block.getColor(region, pos, 0) & 0xFFFFFF;
                                }
                                continue;
                            }
                        }
                        emit(dispatcher, region, mesh, tess, state, pos, x, y, z, out, true, true);
                    }
                }
            }
        } finally {
            tess.offset(0, 0, 0);
        }
        if (cells != null) {
            mesh.exportCells(cells);
            final byte[] per = GpuClasses.faceTable();
            final boolean ao = Minecraft.isAmbientOcclusionEnabled(), merge = true;
            final int[] saved = SAVED.get();
            saved[0] = 0;
            final int total =
                    CubeFaces.count(
                            cells,
                            per,
                            GpuClasses.mergeTable(),
                            ao,
                            merge,
                            FACING,
                            out.gpuFaces,
                            MARKS.get(),
                            saved);
            out.gpuMerge = merge;
            if (total > 0) {
                out.gpuCells = cells;
                out.gpuAo = ao;
            } else {
                java.util.Arrays.fill(out.gpuFaces, 0);
            }
        }
        out.conn = connectivity(region);
    }

    private static final ThreadLocal<boolean[]> OPEN =
            ThreadLocal.withInitial(() -> new boolean[4096]);

    private static int connectivity(WorldSnapshot region) {
        final boolean[] open = OPEN.get();
        int solid = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    final BlockState st = region.stateAt(x, y, z);
                    final boolean o = st == null || !st.getBlock().isOpaqueCube();
                    open[y << 8 | z << 4 | x] = o;
                    if (!o) {
                        solid++;
                    }
                }
            }
        }
        return solid == 0
                ? dev.apex.terrain.Visibility.ALL
                : dev.apex.terrain.Visibility.connectivity(open);
    }
}
