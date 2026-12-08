package dev.apex.misc;

import dev.apex.terrain.Terrain;

public final class Cadence {
    private Cadence() {}

    public static final double MIN = 0.4, MAX = 2.5;
    private static double scale = 1.0;
    private static long last;
    private static double ref = 8.0;
    private static double dev = 1.0;
    private static long cutAt;

    public static double scale() {
        return scale;
    }

    public static long scaled(long v) {
        return Math.max(1L, (long) (v * scale));
    }

    public static double scaled(double v) {
        return v * scale;
    }

    public static int budget(int base) {
        if (usedNs >= poolNs || late()) {
            return 1;
        }
        final double left = Math.min(1.0, 2.0 * (poolNs - usedNs) / (double) Math.max(1L, poolNs));
        return Math.max(1, (int) Math.round(base * scale * left));
    }

    private static final double POOL_FRAC = 0.6;
    private static long poolNs = 2_000_000L, usedNs;
    private static double refBase = 6.0;
    private static long debtNs;
    private static long frameStart, deadlineNs = 16_000_000L;
    private static boolean lateThis;

    public static boolean late() {
        if (frameStart == 0L) {
            return false;
        }
        if (!lateThis && System.nanoTime() - frameStart > deadlineNs) {
            lateThis = true;
        }
        return lateThis;
    }

    public static long allowance(long minNs, long maxNs) {
        if (late()) {
            return Math.min(minNs, maxNs);
        }
        return Math.max(minNs, Math.min(maxNs, poolNs - usedNs));
    }

    public static void spent(long ns) {
        if (ns > 0L) {
            usedNs += ns;
        }
    }

    public static boolean exhausted() {
        return usedNs >= poolNs || late();
    }

    public static final class Cost {
        private double ns;

        public Cost(long initialNs) {
            this.ns = initialNs;
        }

        public void add(long tookNs, int items) {
            if (tookNs <= 0L || items <= 0) {
                return;
            }
            final double per = tookNs / (double) items;
            this.ns += (per - this.ns) * (per > this.ns ? 0.3 : 0.05);
        }

        public boolean fits(long elapsedNs, long allowedNs) {
            return elapsedNs + (long) this.ns <= allowedNs;
        }
    }

    private static boolean hooked;

    private static int risingFrames;

    public static void frame() {
        final long now = System.nanoTime();
        final long prev = last;
        last = now;
        final double shownMs = (now - prev) / 1.0e6;
        final double ms = Math.max(0.05, shownMs);
        if (prev == 0L || shownMs > 250.0) {
            frameStart = now;
            usedNs = 0L;
            lateThis = false;
            return;
        }
        ref += (ms - ref) * (ms < ref ? 0.05 : 0.004);
        final double over = ms - ref;
        if (over > 0.0) {
            dev += (over - dev) * 0.02;
        }
        final double limit = ref + Math.max(1.5 * dev, 0.8) + 0.25 * ref;
        final long t = now / 1_000_000L;
        risingFrames = ms > ref + Math.max(dev, 0.3) ? risingFrames + 1 : 0;
        if (ms > limit || risingFrames >= 3) {
            if (t - cutAt >= 40) {
                scale = Math.max(MIN, scale * (ms > limit ? 0.6 : 0.8));
                cutAt = t;
                risingFrames = 0;
            }
        } else if (ms < ref + 0.5 * dev) {
            scale = Math.min(MAX, scale + 0.3 * ms / 1000.0);
        }
        final double baseMs = Math.max(0.05, ms - usedNs / 1.0e6);
        refBase += (baseMs - refBase) * (baseMs < refBase ? 0.05 : 0.004);
        debtNs = Math.max(0L, debtNs / 2 + Math.max(0L, usedNs - poolNs));
        double target = refBase * (1.0 + POOL_FRAC * scale);
        final double predicted = refBase + Math.max(0.0, baseMs - refBase) * 0.7;
        deadlineNs = (long) (Math.max(target, ref) * 1.0e6 * 1.1) + 300_000L;
        poolNs =
                Math.max(
                        150_000L,
                        Math.min(6_000_000L, (long) ((target - predicted) * 1.0e6) - debtNs));
        usedNs = 0L;
        frameStart = now;
        lateThis = false;
        if (!hooked) {
            hooked = true;
            Terrain.uploadBudget = () -> allowance(300_000L, (long) (2_500_000L * scale));
            Terrain.uploadSpent = Cadence::spent;
            Terrain.uploadLate = Cadence::late;
        }
    }
}
