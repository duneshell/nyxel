package dev.apex.misc;

import java.util.Arrays;

public final class HoldGate {
    private static final int N = 96, HOLD = 900, SKIP = 4;
    private final long[][] v = new long[2][N];
    private final int[] n = new int[2];
    private long last;
    private boolean prevApplicable;
    private int prevMode = 1, mode = 1, left, skip;
    private boolean settled;

    public boolean frame(boolean applicable) {
        final long now = System.nanoTime();
        final long dt = now - last;
        last = now;
        if (settled) {
            if (--left <= 0) {
                settled = false;
                n[0] = 0;
                n[1] = 0;
                mode = 1;
                skip = SKIP;
            }
        } else if (prevApplicable && dt > 0L && dt < 50_000_000L) {
            if (skip > 0) {
                skip--;
            } else if (n[prevMode] < N) {
                v[prevMode][n[prevMode]++] = dt;
            }
            if (n[1] == N && n[0] < N) {
                if (mode != 0) {
                    skip = SKIP;
                }
                mode = 0;
            } else if (n[0] == N && n[1] == N) {
                mode = median(v[0]) < median(v[1]) * 0.97 ? 0 : 1;
                settled = true;
                left = HOLD;
            }
        }
        prevApplicable = applicable;
        prevMode = mode;
        return !applicable || mode == 1;
    }

    private static long median(long[] a) {
        final long[] c = a.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }
}
