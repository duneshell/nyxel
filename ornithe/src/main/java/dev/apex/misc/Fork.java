package dev.apex.misc;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class Fork {
    public interface Part {
        void run(int part, int from, int to) throws Throwable;
    }

    private final ExecutorService pool;
    private final int helpers;

    public Fork(int helpers, final String threadName) {
        this.helpers = helpers;
        final AtomicInteger id = new AtomicInteger();
        final java.util.concurrent.ThreadPoolExecutor tp =
                new java.util.concurrent.ThreadPoolExecutor(
                        helpers,
                        helpers,
                        60L,
                        java.util.concurrent.TimeUnit.SECONDS,
                        new java.util.concurrent.LinkedBlockingQueue<Runnable>(),
                        new ThreadFactory() {
                            @Override
                            public Thread newThread(Runnable r) {
                                Thread t = new Thread(r, threadName + "-" + id.incrementAndGet());
                                t.setDaemon(true);
                                return t;
                            }
                        });
        tp.allowCoreThreadTimeOut(true);
        this.pool = tp;
    }

    public int partsFor(int n, int minPerPart) {
        return Math.max(1, Math.min(this.helpers + 1, n / Math.max(1, minPerPart)));
    }

    public int maxParts() {
        return this.helpers + 1;
    }

    private double waitRatio;
    private long inlineUntil;
    private int samples;

    public boolean parallelFor(final int n, int minPerPart, final Part body) {
        final int parts = partsFor(n, minPerPart);
        if (parts < 2) {
            return false;
        }
        if (System.nanoTime() < inlineUntil) {
            return false;
        }
        final CountDownLatch done = new CountDownLatch(parts - 1);
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        for (int p = 1; p < parts; p++) {
            final int part = p;
            final int from = (int) ((long) n * part / parts);
            final int to = (int) ((long) n * (part + 1) / parts);
            Runnable job =
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                body.run(part, from, to);
                            } catch (Throwable t) {
                                failure.compareAndSet(null, t);
                            } finally {
                                done.countDown();
                            }
                        }
                    };
            try {
                this.pool.execute(job);
            } catch (RejectedExecutionException e) {
                job.run();
            }
        }
        final long ownStart = System.nanoTime();
        try {
            body.run(0, 0, (int) ((long) n / parts));
        } catch (Throwable t) {
            failure.compareAndSet(null, t);
        }
        final long ownEnd = System.nanoTime();
        boolean interrupted = false;
        while (true) {
            try {
                done.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        final long waited = System.nanoTime() - ownEnd, own = Math.max(1L, ownEnd - ownStart);
        waitRatio += ((double) waited / own - waitRatio) * 0.1;
        if (++samples >= 16 && waitRatio > 0.25) {
            inlineUntil = System.nanoTime() + 10_000_000_000L;
            waitRatio = 0.0;
            samples = 0;
        }
        Throwable t = failure.get();
        if (t != null) {
            if (t instanceof RuntimeException) {
                throw (RuntimeException) t;
            }
            if (t instanceof Error) {
                throw (Error) t;
            }
            throw new RuntimeException(t);
        }
        return true;
    }
}
