package dev.apex.misc;

import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Vblank {
    private Vblank() {}

    private static final long DRM_IOCTL_WAIT_VBLANK = 0xC018643AL;
    private static final int DRM_VBLANK_RELATIVE = 0x1;

    private static MethodHandle ioctl;
    private static ByteBuffer buf;
    private static Object seg;
    private static int fd = -1;
    private static volatile boolean ready, started;

    private static volatile long vblankNs;
    private static volatile double periodNs;

    static boolean ready() {
        return ready;
    }

    static long lastVblank() {
        return vblankNs;
    }

    static double period() {
        return periodNs;
    }

    static void start(double hzHint) {
        if (started) {
            return;
        }
        restart(hzHint, -1);
    }

    private static volatile int generation;

    static void restart(double hz, int crtc) {
        started = true;
        ready = false;
        final int gen = ++generation;
        final Thread t = new Thread(() -> calibrate(hz, crtc, gen), "Nyxel-Vblank");
        t.setDaemon(true);
        t.start();
    }

    private static boolean linked, linkFailed;

    private static MethodHandle dwm;
    private static Object dwmSeg;
    private static ByteBuffer dwmBuf;
    private static int dwmSize;
    private static boolean dwmPacked, winTried;
    private static double qpcNs;

    private static synchronized boolean winLink() {
        if (winTried) {
            return dwm != null;
        }
        winTried = true;
        try {
            final MethodHandle qpf =
                    Native.fn("kernel32", "QueryPerformanceFrequency", Native.INT, Native.ADDRESS);
            final MethodHandle d =
                    Native.fn(
                            "dwmapi",
                            "DwmGetCompositionTimingInfo",
                            Native.INT,
                            Native.ADDRESS,
                            Native.ADDRESS);
            if (qpf == null || d == null) {
                return false;
            }
            final Object f = Native.alloc(8);
            qpf.invokeWithArguments(f);
            final long freq = Native.buffer(f).getLong(0);
            if (freq <= 0L) {
                return false;
            }
            qpcNs = 1.0e9 / freq;
            dwmSeg = Native.alloc(512);
            dwmBuf = Native.buffer(dwmSeg);
            for (int size : new int[] {292, 320}) {
                dwmBuf.putInt(0, size);
                if ((Integer) d.invokeWithArguments(Native.NULL, dwmSeg) == 0) {
                    dwmSize = size;
                    dwmPacked = size == 292;
                    dwm = d;
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static double[] winQuery() {
        try {
            dwmBuf.putInt(0, dwmSize);
            if ((Integer) dwm.invokeWithArguments(Native.NULL, dwmSeg) != 0) {
                return null;
            }
            final long num = dwmBuf.getInt(4) & 0xFFFFFFFFL, den = dwmBuf.getInt(8) & 0xFFFFFFFFL;
            final long periodQpc = dwmBuf.getLong(dwmPacked ? 12 : 16);
            final long vblankQpc = dwmBuf.getLong(dwmPacked ? 28 : 32);
            final double rate = den > 0L ? num / (double) den : 0.0;
            final double period = rate > 0.0 ? 1.0e9 / rate : periodQpc * qpcNs;
            return new double[] {rate > 0.0 ? rate : 1.0e9 / period, vblankQpc * qpcNs, period};
        } catch (Throwable t) {
            return null;
        }
    }

    private static void calibrateWindows(int gen) {
        if (!winLink()) {
            return;
        }
        final double[] q = winQuery();
        if (q == null || gen != generation) {
            return;
        }
        if (Math.abs(System.nanoTime() - (long) q[1]) > 1_000_000_000L) {
            return;
        }
        synchronized (Vblank.class) {
            periodNs = q[2];
            vblankNs = (long) q[1];
        }
        ready = true;
    }

    private static void calibrate(double hzHint, int crtcPref, int gen) {
        if (Native.WINDOWS) {
            calibrateWindows(gen);
            return;
        }
        if (!Native.LINUX) {
            return;
        }
        try {
            synchronized (Vblank.class) {
                if (!linked && !linkFailed) {
                    linked = link();
                    linkFailed = !linked;
                }
            }
            if (!linked) {
                return;
            }
            double bestErr = Double.MAX_VALUE;
            int bestBits = -1;
            double bestP = 0.0;
            final int[] order = new int[7];
            int no = 0;
            if (crtcPref >= 0 && crtcPref < 32) {
                order[no++] = crtcPref;
            }
            for (int c = 0; c < 6; c++) {
                if (c != crtcPref) {
                    order[no++] = c;
                }
            }
            for (int oi = 0; oi < no; oi++) {
                final int crtc = order[oi];
                if (gen != generation) {
                    return;
                }
                final int bits = DRM_VBLANK_RELATIVE | ((crtc << 1) & 0x3e);
                final long[] a = query(bits);
                if (a == null) {
                    continue;
                }
                Thread.sleep(120L);
                final long[] b = query(bits);
                if (b == null || b[0] - a[0] < 2) {
                    continue;
                }
                final double p = (b[1] - a[1]) / (double) (b[0] - a[0]);
                final double err =
                        hzHint > 0.0 ? Math.abs(p - 1.0e9 / hzHint) / (1.0e9 / hzHint) : p / 1.0e9;
                if (err < bestErr) {
                    bestErr = err;
                    bestBits = bits;
                    bestP = p;
                }
                if (crtc == crtcPref && hzHint > 0.0 && err < 0.03) {
                    break;
                }
            }
            if (gen != generation) {
                return;
            }
            if (bestBits < 0 || (hzHint > 0.0 && bestErr > 0.03)) {
                return;
            }
            synchronized (Vblank.class) {
                periodNs = bestP;
                final long[] s = query(bestBits);
                if (s == null) {
                    return;
                }
                if (Math.abs(System.nanoTime() - s[1]) > 1_000_000_000L) {
                    return;
                }
                vblankNs = s[1];
            }
            if (gen != generation) {
                return;
            }
            ready = true;
        } catch (Throwable t) {
        }
    }

    private static long[] query(int bits) {
        try {
            buf.putInt(0, bits);
            buf.putInt(4, 0);
            buf.putLong(8, 0L);
            buf.putLong(16, 0L);
            final int r = (Integer) ioctl.invokeWithArguments(fd, DRM_IOCTL_WAIT_VBLANK, seg);
            if (r != 0) {
                return null;
            }
            final long seq = buf.getInt(4) & 0xFFFFFFFFL;
            final long ns = buf.getLong(8) * 1_000_000_000L + buf.getLong(16) * 1_000L;
            return new long[] {seq, ns};
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean link() throws Throwable {
        final Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
        final Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
        final Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
        final Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
        final Class<?> descC = Class.forName("java.lang.foreign.FunctionDescriptor");
        final Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
        final Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");
        final Class<?> arenaC = Class.forName("java.lang.foreign.Arena");
        final Class<?> allocC = Class.forName("java.lang.foreign.SegmentAllocator");

        final Object linker = linkerC.getMethod("nativeLinker").invoke(null);
        final Object lookup = linkerC.getMethod("defaultLookup").invoke(linker);
        final java.util.Optional<?> openSym =
                (java.util.Optional<?>)
                        lookupC.getMethod("find", String.class).invoke(lookup, "open");
        final java.util.Optional<?> ioctlSym =
                (java.util.Optional<?>)
                        lookupC.getMethod("find", String.class).invoke(lookup, "ioctl");
        if (!openSym.isPresent() || !ioctlSym.isPresent()) {
            return false;
        }
        final Object jInt = valueC.getField("JAVA_INT").get(null);
        final Object jLong = valueC.getField("JAVA_LONG").get(null);
        final Object addr = valueC.getField("ADDRESS").get(null);
        final Object noOpts = java.lang.reflect.Array.newInstance(optC, 0);
        final java.lang.reflect.Method of =
                descC.getMethod(
                        "of", layoutC, java.lang.reflect.Array.newInstance(layoutC, 0).getClass());
        final java.lang.reflect.Method down =
                linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass());

        final Object openArgs = java.lang.reflect.Array.newInstance(layoutC, 2);
        java.lang.reflect.Array.set(openArgs, 0, addr);
        java.lang.reflect.Array.set(openArgs, 1, jInt);
        final MethodHandle open =
                (MethodHandle)
                        down.invoke(linker, openSym.get(), of.invoke(null, jInt, openArgs), noOpts);

        final Object ioArgs = java.lang.reflect.Array.newInstance(layoutC, 3);
        java.lang.reflect.Array.set(ioArgs, 0, jInt);
        java.lang.reflect.Array.set(ioArgs, 1, jLong);
        java.lang.reflect.Array.set(ioArgs, 2, addr);
        ioctl =
                (MethodHandle)
                        down.invoke(linker, ioctlSym.get(), of.invoke(null, jInt, ioArgs), noOpts);

        final Object arena = arenaC.getMethod("global").invoke(null);
        seg = allocC.getMethod("allocate", long.class).invoke(arena, 24L);
        buf =
                ((ByteBuffer) segC.getMethod("asByteBuffer").invoke(seg))
                        .order(ByteOrder.nativeOrder());

        final java.io.File[] cards = new java.io.File("/sys/class/drm").listFiles();
        final java.util.List<String> order = new java.util.ArrayList<>();
        if (cards != null) {
            java.util.Arrays.sort(cards);
            for (java.io.File c : cards) {
                if (c.getName().matches("card\\d+")
                        && new java.io.File(c, "device/mem_info_vram_used").canRead()) {
                    order.add(c.getName());
                }
            }
            for (java.io.File c : cards) {
                if (c.getName().matches("card\\d+") && !order.contains(c.getName())) {
                    order.add(c.getName());
                }
            }
        }
        for (String name : order) {
            final Object path;
            try {
                path =
                        allocC.getMethod("allocateFrom", String.class)
                                .invoke(arena, "/dev/dri/" + name);
            } catch (NoSuchMethodException old) {
                return false;
            }
            final int f = (Integer) open.invokeWithArguments(path, 02 | 02000000);
            if (f >= 0) {
                fd = f;
                if (query(DRM_VBLANK_RELATIVE) != null || query(DRM_VBLANK_RELATIVE | 2) != null) {
                    return true;
                }
            }
        }
        return false;
    }
}
