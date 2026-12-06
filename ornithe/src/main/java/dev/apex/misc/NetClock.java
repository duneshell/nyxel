package dev.apex.misc;

public final class NetClock {
    private NetClock() {}

    private static final long T = 50_000_000L, BURST = 3_000_000L;
    private static long origin, lastArrival, lastStamp, lastBurst, len = T;
    public static volatile double err, resyncs, tickLen = 0.05;

    public static long align(long a) {
        if (origin == 0L || a - lastArrival > 2_000_000_000L) {
            origin = a;
            lastArrival = lastStamp = a;
            return a;
        }
        if (a - lastArrival < BURST) {
            lastArrival = a;
            return lastStamp;
        }
        lastArrival = a;
        if (lastBurst != 0L) {
            final long d = a - lastBurst;
            final long k = Math.max(1L, Math.round(d / (double) len));
            if (k <= 3L) {
                len += (d / k - len) / 50;
                len = Math.max(45_000_000L, Math.min(200_000_000L, len));
                tickLen = len / 1.0e9;
            }
        }
        lastBurst = a;
        final long n = Math.round((a - origin) / (double) len);
        final long tick = origin + n * len;
        final long e = a - tick;
        if (Math.abs(e) > len * 2 / 5) {
            origin += e;
            resyncs++;
            lastStamp = a;
            return a;
        }
        origin += e / 20;
        err += (Math.abs(e) / 1.0e6 - err) * 0.05;
        lastStamp = Math.max(tick, lastStamp + 1L);
        return lastStamp;
    }
}
