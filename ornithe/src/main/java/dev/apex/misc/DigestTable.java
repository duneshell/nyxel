package dev.apex.misc;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class DigestTable<R> {
    private static final int PENDING = 0, RUNNING = 1, DONE = 2, FAILED = 3, ABANDONED = 4;

    private static final class Task<R> implements Runnable {
        final int mask;
        final AtomicInteger state = new AtomicInteger(PENDING);
        volatile Callable<R> job;
        volatile R result;

        Task(int mask, Callable<R> job) {
            this.mask = mask;
            this.job = job;
        }

        @Override
        public void run() {
            Callable<R> j = this.job;
            if (j == null || !this.state.compareAndSet(PENDING, RUNNING)) {
                this.job = null;
                return;
            }
            try {
                R r = j.call();
                this.result = r;
                if (!this.state.compareAndSet(RUNNING, DONE)) {
                    this.result = null;
                }
            } catch (Throwable t) {
                this.state.compareAndSet(RUNNING, FAILED);
            } finally {
                this.job = null;
            }
        }
    }

    private final Map<byte[], Task<R>> tasks =
            Collections.synchronizedMap(new WeakHashMap<byte[], Task<R>>());
    private final Executor executor;
    private final int maxOutstanding;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicLong failed = new AtomicLong();

    public DigestTable(Executor executor, int maxOutstanding) {
        this.executor = executor;
        this.maxOutstanding = maxOutstanding;
    }

    public void submit(byte[] key, int mask, Callable<R> job) {
        if (key == null || this.tasks.size() >= this.maxOutstanding) {
            return;
        }
        final Task<R> t = new Task<R>(mask, job);
        this.tasks.put(key, t);
        this.inFlight.incrementAndGet();
        try {
            this.executor.execute(
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                t.run();
                            } finally {
                                DigestTable.this.inFlight.decrementAndGet();
                            }
                        }
                    });
        } catch (RejectedExecutionException e) {
            this.inFlight.decrementAndGet();
            this.tasks.remove(key);
        }
    }

    public R take(byte[] key, int mask) {
        if (key == null) {
            return null;
        }
        Task<R> t = this.tasks.remove(key);
        if (t == null) {
            return null;
        }
        if (t.mask != mask) {
            t.state.set(ABANDONED);
            return null;
        }
        switch (t.state.get()) {
            case DONE:
                {
                    R r = t.result;
                    if (r != null) {
                        return r;
                    }
                    return null;
                }
            case FAILED:
                this.failed.incrementAndGet();
                return null;
            default:
                if (!t.state.compareAndSet(PENDING, ABANDONED)) {
                    t.state.compareAndSet(RUNNING, ABANDONED);
                }
                return null;
        }
    }

    public long failed() {
        return this.failed.get();
    }

    public int size() {
        return this.tasks.size();
    }
}
