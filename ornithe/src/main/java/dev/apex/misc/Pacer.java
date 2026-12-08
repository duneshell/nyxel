package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import java.util.concurrent.locks.LockSupport;

public final class Pacer {
    private Pacer() {}

    private static long next;
    private static boolean inputBroken;
    private static long lastPump;
    private static boolean broken;

    public static void sync(int fps) {
        if (broken) {
            legacy(fps);
            return;
        }
        try {
            if (fps <= 0 || fps >= 1000 || vsyncPaces(fps)) {
                next = 0L;
                return;
            }
            final long frame = 1_000_000_000L / fps;
            long now = System.nanoTime();
            if (next == 0L || now - next > frame * 4L) {
                next = now;
            }
            next += frame;
            waitUntil(next, frame);
        } catch (Throwable t) {
            broken = true;
            Apex.LOG.warn("Pacer failed, falling back to the vanilla limiter", t);
            legacy(fps);
        }
    }

    private static java.lang.reflect.Method mSync, mCreated, mPump;
    private static boolean reflected, reflectFailed;

    private static void reflect() {
        if (reflected) {
            return;
        }
        reflected = true;
        try {
            Class<?> d = Class.forName("org.lwjgl.opengl.Display");
            mSync = d.getMethod("sync", int.class);
            mCreated = d.getMethod("isCreated");
            mPump = d.getMethod("processMessages");
        } catch (Throwable t) {
            reflectFailed = true;
        }
    }

    public static void legacy(int fps) {
        reflect();
        if (reflectFailed) {
            return;
        }
        try {
            mSync.invoke(null, fps);
        } catch (Throwable t) {
            reflectFailed = true;
        }
    }

    private static long lastNow;

    public static void inputNow() {
        if (inputBroken) {
            return;
        }
        final long t = System.nanoTime();
        if (t - lastNow < 250_000L || t - lastPump < 250_000L) {
            return;
        }
        lastNow = t;
        lastPump = t;
        try {
            reflect();
            if (!reflectFailed && (Boolean) mCreated.invoke(null)) {
                mPump.invoke(null);
            }
        } catch (Throwable e) {
            inputBroken = true;
            Apex.LOG.warn("Late input poll failed and was disabled", e);
        }
    }

    public static void lateInput() {
        if (inputBroken) {
            return;
        }
        try {
            final long t = System.nanoTime();
            if (t - lastPump < 1_000_000L) {
                return;
            }
            lastPump = t;
            reflect();
            if (!reflectFailed && (Boolean) mCreated.invoke(null)) {
                mPump.invoke(null);
            }
        } catch (Throwable t) {
            inputBroken = true;
            Apex.LOG.warn("Late input poll failed and was disabled", t);
        }
    }

    public static long lastPoll() {
        return lastPump;
    }

    public static long frameTimeNs() {
        return System.nanoTime();
    }

    private static double hz = -1.0;

    public static double refreshHz() {
        if (hz < 0.0) {
            try {
                final Object mode =
                        Class.forName("org.lwjgl.opengl.Display")
                                .getMethod("getDesktopDisplayMode")
                                .invoke(null);
                final int f = (Integer) mode.getClass().getMethod("getFrequency").invoke(mode);
                hz = f >= 24 && f <= 1000 ? f : 0.0;
            } catch (Throwable t) {
                hz = 0.0;
            }
        }
        return hz;
    }

    private static boolean vsyncPaces(int fps) {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final double r = refreshHz();
        return mc != null
                && mc.options != null
                && mc.options.vsync
                && !Hitchless.active
                && r > 0.0
                && fps >= r;
    }

    private static double overshootHi = 100_000.0;
    private static boolean timerAsked;

    private static void waitUntil(long target, long maxSpin) {
        if (!timerAsked) {
            timerAsked = true;
            if (Native.WINDOWS) {
                try {
                    final java.lang.invoke.MethodHandle tbp =
                            Native.fn("winmm", "timeBeginPeriod", Native.INT, Native.INT);
                    if (tbp != null) {
                        tbp.invokeWithArguments(1);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        final long spin =
                Math.min(
                        maxSpin,
                        Math.max(
                                ApexConfig.spinMicros * 1000L,
                                (long) (overshootHi * 1.5) + 50_000L));
        long left;
        while ((left = target - System.nanoTime()) > spin) {
            final long req = left - spin;
            final long t0 = System.nanoTime();
            LockSupport.parkNanos(req);
            final long over = System.nanoTime() - t0 - req;
            if (over > 0L) {
                overshootHi += (over - overshootHi) * (over > overshootHi ? 0.2 : 0.01);
            }
        }
        while (target - System.nanoTime() > 0L) {
            Thread.onSpinWait();
        }
    }
}
