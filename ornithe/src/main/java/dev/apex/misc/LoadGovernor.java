package dev.apex.misc;

import dev.apex.ApexConfig;

public final class LoadGovernor {
    private LoadGovernor() {}

    private static long last;
    private static double ema = 4.0;
    private static int level;
    private static long changedAt;

    public static int level() {
        return level;
    }

    public static void frame() {
        final long now = System.nanoTime();
        final long prev = last;
        last = now;
        if (prev == 0L) {
            return;
        }
        final double ms = (now - prev) / 1.0e6;
        if (ms > 250.0) {
            return;
        }
        ema += (ms - ema) * 0.06;
        final int want =
                ema >= ApexConfig.loadLevel2Ms ? 2 : ema >= ApexConfig.loadLevel1Ms ? 1 : 0;
        if (want == level) {
            return;
        }
        final long t = now / 1_000_000L;
        if ((want > level && t - changedAt >= 150) || (want < level && t - changedAt >= 1500)) {
            level = want;
            changedAt = t;
        }
    }

    public static int particleDistance(int configured) {
        return level == 0
                ? configured
                : level == 1 ? Math.min(configured, 36) : Math.min(configured, 24);
    }
}
