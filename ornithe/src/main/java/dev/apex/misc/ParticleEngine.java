package dev.apex.misc;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.state.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

public final class ParticleEngine {
    private ParticleEngine() {}

    public static int tick;
    private static boolean failed;

    private static final class Scratch {
        final List<Box> boxes = new ArrayList<Box>(32);
        final BlockPos.Mutable pos = new BlockPos.Mutable();
    }

    private static final Scratch MAIN = new Scratch();
    private static final ThreadLocal<Scratch> OTHER =
            new ThreadLocal<Scratch>() {
                @Override
                protected Scratch initialValue() {
                    return new Scratch();
                }
            };

    private static Scratch scratch() {
        return Thread.currentThread() == dev.apex.Apex.clientThread ? MAIN : OTHER.get();
    }

    public static boolean enabled() {
        return !failed;
    }

    public static boolean move(Entity p, double d, double e, double f) {
        if (p.noClip || p.stepHeight > 0.0F || p.world == null) {
            return false;
        }
        try {
            run(p, d, e, f);
            return true;
        } catch (Throwable t) {
            failed = true;
            System.err.println("[Apex] Particle engine switched off: " + t);
            return false;
        }
    }

    private static void run(Entity p, double d, double e, double f) {
        final double od = d, oe = e, of = f;
        if (od == 0.0 && oe == 0.0 && of == 0.0) {
            p.collidingHorizontally = false;
            p.collidingVertically = false;
            p.colliding = false;
            p.onGround = false;
            return;
        }
        final World w = p.world;
        Box b = p.getShape();
        final Scratch sc = scratch();
        collect(w, p, b.grow(d, e, f), sc);
        final List<Box> list = sc.boxes;
        final int n = list.size();

        for (int i = 0; i < n; i++) {
            e = list.get(i).intersectY(b, e);
        }
        b = b.move(0.0, e, 0.0);
        for (int i = 0; i < n; i++) {
            d = list.get(i).intersectX(b, d);
        }
        b = b.move(d, 0.0, 0.0);
        for (int i = 0; i < n; i++) {
            f = list.get(i).intersectZ(b, f);
        }
        b = b.move(0.0, 0.0, f);

        p.setShape(b);
        p.x = (b.minX + b.maxX) * 0.5;
        p.y = b.minY;
        p.z = (b.minZ + b.maxZ) * 0.5;
        p.collidingHorizontally = od != d || of != f;
        p.collidingVertically = oe != e;
        p.onGround = p.collidingVertically && oe < 0.0;
        p.colliding = p.collidingHorizontally || p.collidingVertically;
        if (od != d) {
            p.velocityX = 0.0;
        }
        if (of != f) {
            p.velocityZ = 0.0;
        }
        if (oe != e) {
            w.getBlockState(
                            sc.pos.set(
                                    MathHelper.floor(p.x),
                                    MathHelper.floor(p.y - 0.2F),
                                    MathHelper.floor(p.z)))
                    .getBlock()
                    .beforeCollision(w, p);
        }
        list.clear();
    }

    private static void collect(World w, Entity p, Box box, Scratch sc) {
        final List<Box> out = sc.boxes;
        out.clear();
        final int x0 = MathHelper.floor(box.minX), x1 = MathHelper.floor(box.maxX + 1.0);
        final int y0 = MathHelper.floor(box.minY) - 1, y1 = MathHelper.floor(box.maxY + 1.0);
        final int z0 = MathHelper.floor(box.minZ), z1 = MathHelper.floor(box.maxZ + 1.0);
        final BlockPos.Mutable m = sc.pos;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                if (!w.isChunkLoaded(m.set(x, 64, z))) {
                    continue;
                }
                for (int y = y0; y < y1; y++) {
                    m.set(x, y, z);
                    BlockState s = w.getBlockState(m);
                    s.getBlock().addCollisions(w, m, s, box, out, p);
                }
            }
        }
    }

    public static void nextTick() {
        tick++;
    }

    public static <T> void compact(List<T> list, java.util.function.Predicate<T> dead) {
        int w = 0;
        final int n = list.size();
        for (int r = 0; r < n; r++) {
            T t = list.get(r);
            if (!dead.test(t)) {
                if (w != r) {
                    list.set(w, t);
                }
                w++;
            }
        }
        if (w != n) {
            list.subList(w, n).clear();
        }
    }
}
