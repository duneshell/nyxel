package dev.apex.misc;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.entity.Entity;

import java.util.HashSet;

public final class FirstSight {
    private FirstSight() {}

    private static final long BUDGET_NS = Long.getLong("nyxel.firstSight.budgetUs", 1500L) * 1000L;
    private static final int MAX_PER_FRAME = 32;
    private static final IntOpenHashSet SEEN = new IntOpenHashSet();
    private static final HashSet<Class<?>> KINDS = new HashSet<>();
    private static Object world;
    private static int frame = -1, admitted;
    private static long spent;
    private static boolean kindLeft;
    private static Entity timing;
    private static final Cadence.Cost DRAW = new Cadence.Cost(150_000L);
    private static long timingStart;

    public static boolean admit(Entity e) {
        if (e.world != world) {
            world = e.world;
            SEEN.clear();
        }
        final int id = e.getNetworkId();
        if (SEEN.contains(id)) {
            return true;
        }
        final int fr = PlayerLod.frame();
        if (fr != frame) {
            frame = fr;
            admitted = 0;
            spent = 0L;
            kindLeft = true;
            FIRST.clear();
            timing = null;
        }
        final long cap = (long) Cadence.scaled((double) BUDGET_NS);
        if (admitted > 0 && (!DRAW.fits(spent, Math.max(300_000L, Math.min(cap, spent + Cadence.allowance(0L, cap))))
                || admitted >= Cadence.budget(MAX_PER_FRAME))) {
            return false;
        }
        final Class<?> k = e.getClass();
        final boolean newKind = !KINDS.contains(k);
        if (newKind && !kindLeft) {
            return false;
        }
        admitted++;
        if (newKind) {
            kindLeft = false;
            KINDS.add(k);
        }
        SEEN.add(id);
        FIRST.add(id);
        return true;
    }

    private static final IntOpenHashSet FIRST = new IntOpenHashSet();

    private static final int DS = 8192;
    private static final int[] drawnId = new int[DS], drawnFrame = new int[DS];

    public static boolean drawnRecently(Entity e) {
        final int id = e.getNetworkId();
        final int s = (id * 0x9E3779B1) >>> 19;
        return drawnId[s] == id && PlayerLod.frame() - drawnFrame[s] <= 4;
    }

    public static void drawBegin(Entity e) {
        final int did = e.getNetworkId();
        final int ds = (did * 0x9E3779B1) >>> 19;
        drawnId[ds] = did;
        drawnFrame[ds] = PlayerLod.frame();
        if (timing == null && !FIRST.isEmpty() && FIRST.remove(e.getNetworkId())) {
            timing = e;
            timingStart = System.nanoTime();
        }
    }

    public static void drawEnd(Entity e) {
        if (timing == e) {
            final long d = System.nanoTime() - timingStart;
            spent += d;
            DRAW.add(d, 1);
            Cadence.spent(d);
            timing = null;
        }
    }
}
