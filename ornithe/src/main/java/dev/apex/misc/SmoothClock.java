package dev.apex.misc;

import dev.apex.ApexConfig;

public final class SmoothClock {
    private SmoothClock() {}


    public static double frameSeconds() {
        final long now = Pacer.frameTimeNs();
        return now / 1.0e9;
    }

    public static boolean on() {
        return ApexConfig.smooth;
    }
}
