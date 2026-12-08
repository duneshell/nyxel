package dev.apex.misc;

/** How long skipFrame must wait before it may decide. Not GL. */
final class FramePacing {
    static final long MIN_GAP_NS = 400_000L;

    private FramePacing() {}

    /** Zero unless Hitchless is running: with it off the game must not be capped. */
    static long waitNs(boolean active, boolean dead, long lastSkipNs, long nowNs) {
        return (!active || dead) ? 0L : Math.max(0L, lastSkipNs + MIN_GAP_NS - nowNs);
    }
}
