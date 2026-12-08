package dev.apex.misc;

public final class FrameStats {
    private FrameStats() {}

    private static final float[] MS = new float[1000];
    private static int n, head;
    private static long last;
    public static double inputMs;
    private static double avgNs;

    public static long presentNs() {
        return (long) Math.min(avgNs, 20_000_000.0);
    }

    public static void frame(long now) {
        if (last != 0L) {
            final long d = now - last;
            if (d < 100_000_000L) {
                avgNs += (d - avgNs) * 0.05;
            }
            MS[head] = d / 1.0e6F;
            head = (head + 1) % MS.length;
            if (n < MS.length) {
                n++;
            }
        }
        last = now;
        final long poll = Pacer.lastPoll();
        if (poll != 0L && now > poll && now - poll < 200_000_000L) {
            inputMs += ((now - poll) / 1.0e6 - inputMs) * 0.05;
        }
    }

    public static double[] stats() {
        if (n == 0) {
            return new double[] {0.0, 0.0};
        }
        final float[] c = java.util.Arrays.copyOf(MS, n);
        double sum = 0.0;
        for (float v : c) {
            sum += v;
        }
        java.util.Arrays.sort(c);
        return new double[] {sum / n, c[Math.min(n - 1, (int) (n * 0.99))]};
    }
}
