package dev.apex.mc;

import dev.apex.misc.MatrixMirror;
import dev.apex.terrain.Fog;
import dev.apex.terrain.Terrain;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;

public final class Renderer {
    private static final FloatBuffer MV = buf(), PROJ = buf();
    private static Terrain terrain;
    private static World world;
    private static double cx, cy, cz;
    private static boolean matricesKept;

    private Renderer() {}

    private static FloatBuffer buf() {
        return ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    public static Terrain terrain() {
        return terrain;
    }

    public static boolean nyxelOwnsLayer() {
        return LayerGate.nyxelOwns(terrainFailed());
    }

    public static boolean terrainFailed() {
        final Terrain t = terrain;
        return t != null && t.failed();
    }

    public static void setWorld(World w, int viewDistance) {
        if (terrain != null) {
            terrain.close();
            terrain = null;
        }
        world = w;
        if (w != null) {
            terrain = new Terrain(new McHost(w), viewDistance);
        }
    }

    public static void reload(int viewDistance) {
        if (world != null) {
            setWorld(world, viewDistance);
        }
    }

    public static void markDirty(int x0, int y0, int z0, int x1, int y1, int z1) {
        dev.apex.misc.Quiet.terrainSeq++;
        if (terrain != null) {
            terrain.markDirty(x0, y0, z0, x1, y1, z1);
        }
    }

    private static Terrain earlyFor;

    public static void early(Entity view, float tick) {
        final Terrain t = terrain;
        if (t == null || view == null) {
            return;
        }
        setup(view, tick);
        earlyFor = t;
        try {
            MatrixMirror.projection(PROJ);
            MatrixMirror.modelview(MV);
            final double x = view.prevTickX + (view.x - view.prevTickX) * (double) tick;
            final double y = view.prevTickY + (view.y - view.prevTickY) * (double) tick;
            final double z = view.prevTickZ + (view.z - view.prevTickZ) * (double) tick;
            t.preCull(x, y, z, MV, PROJ);
        } catch (Throwable ignored) {
        }
    }

    public static boolean setupDone() {
        final boolean done = earlyFor != null && earlyFor == terrain;
        earlyFor = null;
        return done;
    }

    public static void preFrame() {
        earlyFor = null;
        if (terrain != null) {
            terrain.preFrame();
        }
    }

    public static void setup(Entity view, double tick) {
        if (terrain == null || view == null) {
            return;
        }
        cx = view.prevTickX + (view.x - view.prevTickX) * tick;
        cy = view.prevTickY + (view.y - view.prevTickY) * tick + view.getEyeHeight();
        cz = view.prevTickZ + (view.z - view.prevTickZ) * tick;
        terrain.frame(cx, cy, cz);
        matricesKept = false;
    }

    public static void draw(BlockLayer layer, double x, double y, double z) {
        final Terrain t = terrain;
        if (t == null) {
            return;
        }
        if (!(matricesKept && (layer == BlockLayer.CUTOUT_MIPPED || layer == BlockLayer.CUTOUT))) {
            MatrixMirror.projection(PROJ);
            MatrixMirror.modelview(MV);
            matricesKept = layer == BlockLayer.SOLID;
        }
        t.draw(dev.apex.mc.McHost.layerOf(layer), x, y, z, MV, PROJ);
    }

    private static float blockEntityTick;
    private static final java.util.function.Consumer<Object> BLOCK_ENTITY =
            o ->
                    net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher.INSTANCE
                            .render(
                                    (net.minecraft.block.entity.BlockEntity) o,
                                    blockEntityTick,
                                    -1);

    public static void blockEntities(float tick) {
        final Terrain t = terrain;
        if (t != null) {
            blockEntityTick = tick;
            t.blockEntities(BLOCK_ENTITY);
        }
    }

    public static boolean entityVisible(Entity e) {
        final Terrain t = terrain;
        if (t == null) {
            return true;
        }
        final Entity p = Minecraft.getInstance().player;
        if (p != null && e != null && root(e) == root(p)) {
            return true;
        }
        final net.minecraft.util.math.Box b = e.getShape();
        final boolean seen =
                b == null || b.isInvalid()
                        ? t.visible(e.x - 1, e.y, e.z - 1, e.x + 1, e.y + 2, e.z + 1)
                        : t.visible(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
        return !dev.apex.cull.EntityMask.modelHidden(seen);
    }

    private static Entity root(Entity e) {
        for (int i = 0; i < 4 && e.vehicle != null; i++) {
            e = e.vehicle;
        }
        return e;
    }

    private static String debugText = "";
    private static long debugAt;

    public static String debug() {
        final long now = System.nanoTime();
        if (now - debugAt > 250_000_000L || debugText.isEmpty()) {
            debugAt = now;
            debugText = (terrain == null ? "Nyxel terrain: none" : terrain.debug());
        }
        return debugText;
    }

    public static void fogColor(float r, float g, float b) {
        Fog.red = r;
        Fog.green = g;
        Fog.blue = b;
    }
}
