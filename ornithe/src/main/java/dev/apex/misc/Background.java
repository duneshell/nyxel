package dev.apex.misc;

import dev.apex.ApexConfig;
import org.lwjgl.opengl.Display;

import java.util.concurrent.locks.LockSupport;

public final class Background {
    private Background() {}

    private static long last, inactiveSince;

    private static final long GRACE_NS = 10_000_000_000L;

    public static void pace() {
        try {
            final boolean visible = Display.isVisible();
            if (Display.isActive() && visible) {
                last = 0L;
                inactiveSince = 0L;
                return;
            }
            if (visible && net.minecraft.client.Minecraft.getInstance().world == null) {
                last = 0L;
                inactiveSince = 0L;
                return;
            }
            final long t = System.nanoTime();
            if (inactiveSince == 0L) {
                inactiveSince = t;
            }
            if (t - inactiveSince < GRACE_NS) {
                last = 0L;
                return;
            }
            final int cap = visible ? 0 : ApexConfig.minimizedFps;
            if (cap <= 0) {
                last = 0L;
                return;
            }
            final long interval = 1_000_000_000L / cap;
            final long now = System.nanoTime();
            if (last != 0L) {
                final long wake = last + interval;
                if (wake > now) {
                    LockSupport.parkNanos(wake - now);
                }
            }
            last = System.nanoTime();
        } catch (Throwable t) {
        }
    }
}
