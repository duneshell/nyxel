package dev.apex.misc;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SkinAsync {
    private SkinAsync() {}

    private static final ExecutorService WORK =
            Executors.newSingleThreadExecutor(
                    r -> {
                        final Thread t = new Thread(r, "Nyxel-SkinDecode");
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    });
    private static final ConcurrentLinkedQueue<Runnable> DONE =
            new ConcurrentLinkedQueue<Runnable>();

    public static <T> void submit(
            final java.util.concurrent.Callable<T> job,
            final java.util.function.Consumer<T> apply,
            final Runnable onFail) {
        WORK.execute(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            final T v = job.call();
                            DONE.add(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            apply.accept(v);
                                        }
                                    });
                        } catch (Throwable t) {
                            DONE.add(onFail);
                        }
                    }
                });
    }

    public static void drain() {
        final long begin = System.nanoTime();
        final long allowed = Cadence.allowance(0L, 4_000_000L);
        for (int i = 0, k = Cadence.budget(2); i < k; i++) {
            if (i > 0 && (Cadence.exhausted() || !JOB.fits(System.nanoTime() - begin, allowed))) {
                return;
            }
            final Runnable r = DONE.poll();
            if (r == null) {
                return;
            }
            final long t0 = System.nanoTime();
            try {
                r.run();
            } catch (Throwable ignored) {
            }
            final long took = System.nanoTime() - t0;
            JOB.add(took, 1);
            Cadence.spent(took);
        }
    }

    private static final Cadence.Cost JOB = new Cadence.Cost(300_000L);
}
