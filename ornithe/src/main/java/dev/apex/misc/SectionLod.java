package dev.apex.misc;

import dev.apex.ApexConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Block;
import net.minecraft.block.CobwebBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LiquidBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TorchBlock;
import dev.apex.terrain.Terrain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public final class SectionLod {
    private SectionLod() {}

    private static final LongOpenHashSet REDUCED = new LongOpenHashSet();
    private static volatile boolean zoomed;
    private static volatile double farD2 = Double.MAX_VALUE;
    private static double nearD2;
    private static float base;
    private static long[] snap = new long[0];
    private static int snapAt, lastFrame = -1, snapAge;
    private static Object owner;
    private static final FloatBuffer PROJ = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private static final ClassValue<Boolean> SMALL = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> c) {
            if (!c.getName().startsWith("net.minecraft.") || LiquidBlock.class.isAssignableFrom(c)) {
                return Boolean.FALSE;
            }
            return PlantBlock.class.isAssignableFrom(c) || SugarCaneBlock.class.isAssignableFrom(c)
                    || TorchBlock.class.isAssignableFrom(c) || AbstractRailBlock.class.isAssignableFrom(c)
                    || LadderBlock.class.isAssignableFrom(c) || RedstoneWireBlock.class.isAssignableFrom(c)
                    || CobwebBlock.class.isAssignableFrom(c);
        }
    };

    private static long key(int sx, int sy, int sz) {
        return ((long) (sx & 0x3FFFFFF) << 38) | ((long) (sz & 0x3FFFFFF) << 12) | (sy & 0xFFF);
    }

    public static boolean far(double camX, double camY, double camZ, int ox, int oy, int oz) {
        if (zoomed) {
            return false;
        }
        final double dx = ox + 8 - camX, dy = oy + 8 - camY, dz = oz + 8 - camZ;
        return dx * dx + dy * dy + dz * dz > farD2;
    }

    public static boolean small(Block b) {
        return SMALL.get(b.getClass());
    }

    public static void built(int ox, int oy, int oz, boolean reduced) {
        final long k = key(ox >> 4, oy >> 4, oz >> 4);
        synchronized (REDUCED) {
            if (reduced) {
                REDUCED.add(k);
            } else {
                REDUCED.remove(k);
            }
        }
    }

    private static int projFrames;
    private static float projLast;

    public static void frame(Terrain m, double cx, double cy, double cz, int renderDistanceChunks, int frameNo) {
        if (frameNo == lastFrame) {
            return;
        }
        lastFrame = frameNo;
        if (owner != m) {
            owner = m;
            synchronized (REDUCED) {
                REDUCED.clear();
            }
            snap = new long[0];
        }
        if ((projFrames++ & 3) == 0 || projLast <= 0.0F) {
            try {
                PROJ.clear();
                MatrixMirror.projection(PROJ);
            } catch (Throwable t) {
                return;
            }
            projLast = PROJ.get(5);
        }
        final float f = projLast;
        if (f > 0.0F) {
            if (base == 0.0F) {
                base = f;
            }
            final boolean z = f > base * 1.3F;
            if (f < base || !z) {
                base += (f - base) * 0.05F;
            } else {
                base += (f - base) * 0.0002F;
            }
            zoomed = z;
        }
        final double far = Math.max(48.0, Math.min(ApexConfig.sectionLodBlocks, renderDistanceChunks * 16 * 0.7));
        farD2 = far * far;
        final double near = Math.max(32.0, far - 24.0);
        nearD2 = near * near;

        if (snapAt >= snap.length || ++snapAge > 120) {
            synchronized (REDUCED) {
                snap = REDUCED.toLongArray();
            }
            snapAt = 0;
            snapAge = 0;
        }
        final boolean all = zoomed;
        int budget = Math.max(2, Cadence.budget(all ? 24 : 6));
        int look = 256;
        while (snapAt < snap.length && budget > 0 && look-- > 0) {
            final long k = snap[snapAt++];
            final int sx = ((int) (k >> 38) << 6) >> 6;
            final int sz = ((int) ((k >> 12) & 0x3FFFFFF) << 6) >> 6;
            final int sy = (int) (k & 0xFFF);
            final double dx = sx * 16 + 8 - cx, dy = sy * 16 + 8 - cy, dz = sz * 16 + 8 - cz;
            if (all || dx * dx + dy * dy + dz * dz < nearD2) {
                synchronized (REDUCED) {
                    REDUCED.remove(k);
                }
                m.rebuild(sx, sy, sz);
                budget--;
            }
        }
    }
}
