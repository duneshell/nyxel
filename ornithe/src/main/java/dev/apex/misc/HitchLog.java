package dev.apex.misc;

import dev.apex.Apex;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;

/**
 * {@code /nyxelhitch}: when a frame takes over 2.5x the running average (and 20 ms), logs its time,
 * the client tick part and the GC time since the last frame; what is left was rendering, the swap
 * or the driver. Off: one boolean test per frame and per tick.
 */
public final class HitchLog {
    private HitchLog() {}

    private static final int MAX_LINES = 300;
    private static boolean on;
    private static long lastFrame, tickStart, tickNs, gcSeen;
    private static double ema = 8.0;
    private static int lines;

    public static boolean command(String s) {
        if (!s.equalsIgnoreCase("/nyxelhitch")) {
            return false;
        }
        on = !on;
        lastFrame = tickStart = tickNs = 0L;
        lines = 0;
        gcSeen = gcMs();
        Apex.LOG.info("hitch log: {}", on ? "on" : "off");
        return true;
    }

    public static void tickBegin() {
        if (on) {
            tickStart = System.nanoTime();
        }
    }

    public static void tickEnd() {
        if (on && tickStart != 0L) {
            tickNs += System.nanoTime() - tickStart;
            tickStart = 0L;
        }
    }

    private static long gcMs() {
        long total = 0L;
        for (final GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0L, b.getCollectionTime());
        }
        return total;
    }

    /** Once per presented frame. */
    public static void frame() {
        if (!on) {
            return;
        }
        final long now = System.nanoTime(), prev = lastFrame, tick = tickNs;
        lastFrame = now;
        tickNs = 0L;
        final long gc = gcMs(), gcDelta = gc - gcSeen;
        gcSeen = gc;
        if (prev == 0L) {
            return;
        }
        final double ms = (now - prev) / 1.0e6, typical = ema;
        if (ms > 2000.0) {
            return; // loading screen, pause or alt-tab
        }
        ema += (ms - ema) * 0.05;
        if (ms >= 20.0 && ms > typical * 2.5 && lines < MAX_LINES) {
            lines++;
            Apex.LOG.info(
                    String.format(
                            "HITCH %.0f ms (typical %.1f): tick %.1f, gc %d, other %.1f",
                            ms,
                            typical,
                            tick / 1.0e6,
                            gcDelta,
                            Math.max(0.0, ms - tick / 1.0e6 - gcDelta)));
        }
    }
}
