package dev.apex.misc;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicReference;

public final class SoundAsync {
    private SoundAsync() {}

    private static final class Entry {
        volatile boolean value = true;
        volatile boolean pending;
        volatile long at;
    }

    private static final ConcurrentHashMap<String, Entry> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Runnable> JOBS = new ConcurrentLinkedQueue<>();
    private static final AtomicReference<Runnable> POS = new AtomicReference<>(),
            ORI = new AtomicReference<>();
    private static final Semaphore WAKE = new Semaphore(0);
    private static final Thread WORKER = new Thread(SoundAsync::run, "Apex-Sound");

    static {
        WORKER.setDaemon(true);
        WORKER.start();
    }

    public static boolean isWorker() {
        return Thread.currentThread() == WORKER;
    }

    public static void command(Runnable r) {
        JOBS.add(r);
        WAKE.release();
    }

    public static void position(Runnable r) {
        POS.set(r);
        WAKE.release();
    }

    public static void orientation(Runnable r) {
        ORI.set(r);
        WAKE.release();
    }

    public static int state(String id) {
        final long now = System.nanoTime();
        Entry e = CACHE.get(id);
        if (e == null) {
            if (CACHE.size() > 6144) {
                CACHE.values().removeIf(x -> now - x.at > 30_000_000_000L && !x.pending);
            }
            e = new Entry();
            e.at = now;
            e.pending = true;
            CACHE.put(id, e);
            return 2;
        }
        if (!e.value) {
            if (now - e.at <= 250_000_000L) {
                return 0;
            }
            if (!e.pending) {
                e.pending = true;
                return 2;
            }
            return 1;
        }
        if (!e.pending && now - e.at > 100_000_000L) {
            e.pending = true;
            return 2;
        }
        return 1;
    }

    public static void refresh(String id, java.util.function.BooleanSupplier real) {
        final Entry e = CACHE.get(id);
        if (e == null) {
            return;
        }
        JOBS.add(
                () -> {
                    boolean v = true;
                    try {
                        v = real.getAsBoolean();
                    } finally {
                        e.value = v;
                        e.at = System.nanoTime();
                        e.pending = false;
                    }
                });
        WAKE.release();
    }

    private static void run() {
        for (; ; ) {
            try {
                WAKE.acquire();
                WAKE.drainPermits();
                Runnable r = POS.getAndSet(null);
                if (r != null) {
                    r.run();
                }
                r = ORI.getAndSet(null);
                if (r != null) {
                    r.run();
                }
                while ((r = JOBS.poll()) != null) {
                    r.run();
                }
            } catch (InterruptedException ie) {
                return;
            } catch (Throwable ignored) {
            }
        }
    }
}
