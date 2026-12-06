package dev.apex.misc;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import dev.apex.Apex;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;

public final class GcTune {
    private GcTune() {}

    private static HotSpotDiagnosticMXBean bean;
    private static long soft, max;

    public static void start() {
        try {
            boolean z = false;
            for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
                z |= b.getName().startsWith("ZGC");
            }
            if (!z) {
                return;
            }
            bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            final VMOption opt = bean.getVMOption("SoftMaxHeapSize");
            if (opt.getOrigin() != VMOption.Origin.DEFAULT && opt.getOrigin() != VMOption.Origin.ERGONOMIC) {
                return;
            }
            max = Runtime.getRuntime().maxMemory();
            final long s = Math.max(2048L << 20, Math.min(max / 2, 3072L << 20));
            if (s >= max) {
                return;
            }
            set(s);
            final Thread t = new Thread(GcTune::watch, "Nyxel-GcTune");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        } catch (Throwable t) {
        }
    }

    private static void set(long s) {
        bean.setVMOption("SoftMaxHeapSize", Long.toString(s));
        soft = s;
    }

    private static void watch() {
        try {
            while (true) {
                Thread.sleep(10_000L);
                long live = 0L;
                for (MemoryPoolMXBean p : ManagementFactory.getMemoryPoolMXBeans()) {
                    final MemoryUsage u = p.getCollectionUsage();
                    if (u != null && p.getName().startsWith("ZGC")) {
                        live += u.getUsed();
                    }
                }
                if (live > soft * 6 / 10 && soft < max * 8 / 10) {
                    final long s = Math.min(max * 8 / 10, Math.max(soft + (512L << 20), live * 2));
                    set(s);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
