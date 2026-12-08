package dev.apex.misc;

public final class ReplayGame {
    private ReplayGame() {}

    private static volatile int[] notDrawn = new int[0];
    private static volatile long notDrawnAt;
    private static int[] skipIds = new int[64];
    private static int skipN;
    private static int[] lastSkipped = new int[0];
    private static int[] gathered = new int[0];
    static volatile long okAt;
    private static volatile int[] acked = new int[0];
    private static volatile long ackedAt;

    private static int frame = Integer.MIN_VALUE, skipped;
    private static boolean wholeFrame;
    private static long nextWholeAt;

    static boolean skip(net.minecraft.entity.living.LivingEntity e, double x, double y, double z) {
        if (!Hitchless.ownsWindow()) {
            return false;
        }
        final int f = PlayerLod.frame();
        final long now = System.nanoTime();
        if (f != frame) {
            frame = f;
            skipped = 0;
            wholeFrame = now >= nextWholeAt;
            if (wholeFrame) {
                nextWholeAt = now + 1_000_000_000L;
            }
        }
        if (wholeFrame) {
            return false;
        }
        if (okAt == 0L || now - okAt > 200_000_000L) {
            return false;
        }
        if (x * x + y * y + z * z > 48.0 * 48.0) {
            return false;
        }
        final int id = e.getNetworkId();
        if (java.util.Arrays.binarySearch(gathered, id) < 0) {
            return false;
        }
        if (now - ackedAt > 3_000_000_000L || java.util.Arrays.binarySearch(acked, id) < 0) {
            return false;
        }
        if (now - notDrawnAt < 2_000_000_000L && java.util.Arrays.binarySearch(notDrawn, id) >= 0) {
            return false;
        }
        if (skipped++ == 0) {
            skipN = 0;
        }
        if (skipN == skipIds.length) {
            skipIds = java.util.Arrays.copyOf(skipIds, skipN * 2);
        }
        skipIds[skipN++] = id;
        return true;
    }

    static boolean endFrame() {
        final boolean r = skipped > 0 && frame == PlayerLod.frame();
        if (r) {
            lastSkipped = java.util.Arrays.copyOf(skipIds, skipN);
            java.util.Arrays.sort(lastSkipped);
        } else {
            lastSkipped = new int[0];
        }
        skipped = 0;
        skipN = 0;
        return r;
    }

    static int[] lastSkipped() {
        return lastSkipped;
    }

    static void publish(
            Object[] refs, Tableau.Shadow[] sh, boolean[] drewIt, int count, int[] skipped) {
        final long now = System.nanoTime();
        final int[] good = new int[count];
        int g = 0;
        for (int i = 0; i < count; i++) {
            if (refs[i] instanceof net.minecraft.entity.living.LivingEntity
                    && drewIt[i]
                    && sh[i] != null
                    && sh[i].extras == null) {
                good[g++] = ((net.minecraft.entity.Entity) refs[i]).getNetworkId();
            }
        }
        final int[] ok = java.util.Arrays.copyOf(good, g);
        java.util.Arrays.sort(ok);
        acked = ok;
        ackedAt = now;
        if (skipped == null || skipped.length == 0) {
            return;
        }
        final int[] ids = new int[skipped.length];
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (refs[i] instanceof net.minecraft.entity.living.LivingEntity
                    && !(drewIt[i] && sh[i] != null && sh[i].extras == null)) {
                final int id = ((net.minecraft.entity.Entity) refs[i]).getNetworkId();
                if (java.util.Arrays.binarySearch(skipped, id) >= 0 && n < ids.length) {
                    ids[n++] = id;
                }
            }
        }
        if (n == 0 && now - notDrawnAt < 2_000_000_000L) {
            return;
        }
        final int[] out = java.util.Arrays.copyOf(ids, n);
        java.util.Arrays.sort(out);
        notDrawn = out;
        notDrawnAt = now;
    }

    static void rebuildable(boolean ok) {
        okAt = ok ? System.nanoTime() : 0L;
    }

    private static final int[] NONE = new int[0];

    static void gathered(Object[] refs, int n) {
        final long ok = okAt;
        if (ok == 0L || System.nanoTime() - ok > 200_000_000L) {
            gathered = NONE;
            return;
        }
        final int[] ids = new int[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (refs[i] instanceof net.minecraft.entity.living.LivingEntity) {
                ids[k++] = ((net.minecraft.entity.Entity) refs[i]).getNetworkId();
            }
        }
        final int[] out = java.util.Arrays.copyOf(ids, k);
        java.util.Arrays.sort(out);
        gathered = out;
    }

    static void cannot() {
        okAt = 0L;
    }
}
