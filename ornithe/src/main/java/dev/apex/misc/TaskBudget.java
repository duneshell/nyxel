package dev.apex.misc;

import dev.apex.ApexConfig;

import java.util.Queue;

public final class TaskBudget {
    private TaskBudget() {}

    private static final int MAX_DEFERRED = 24;
    private static final int DEEP_BACKLOG = 256;

    private static boolean open;
    private static boolean wasLoaded;
    private static long started;
    private static int deferred;
    private static final Cadence.Cost TASK = new Cadence.Cost(60_000L);
    private static long lastCall;

    public static boolean pending(Queue<?> queue, boolean worldLoaded) {
        if (wasLoaded && !worldLoaded) {
            wasLoaded = false;
            synchronized (queue) {
                queue.clear();
            }
            open = false;
            deferred = 0;
            return false;
        }
        wasLoaded = worldLoaded;
        if (queue.isEmpty()) {
            if (open) {
                final long t = System.nanoTime();
                TASK.add(t - lastCall, 1);
                Cadence.spent(t - started);
            }
            open = false;
            deferred = 0;
            return false;
        }
        if (!worldLoaded) {
            return true;
        }
        final long now = System.nanoTime();
        if (!open) {
            open = true;
            started = now;
            lastCall = now;
            return true;
        }
        TASK.add(now - lastCall, 1);
        lastCall = now;
        if (deferred >= MAX_DEFERRED) {
            return true;
        }
        long limit = (long) (Cadence.scaled(ApexConfig.packetBudgetMs) * 1.0e6);
        if (queue.size() > DEEP_BACKLOG) {
            limit *= 3L;
        }
        limit = Cadence.allowance(200_000L, limit);
        if (TASK.fits(now - started, limit)) {
            return true;
        }
        Cadence.spent(now - started);
        open = false;
        deferred++;
        return false;
    }
}
