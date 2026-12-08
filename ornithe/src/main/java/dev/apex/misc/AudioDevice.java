package dev.apex.misc;

import java.lang.reflect.Method;

public final class AudioDevice {
    private AudioDevice() {}

    private static final int DEFAULT_ALL = 0x1012, DEFAULT = 0x1004;
    private static volatile boolean changed;
    private static boolean started, broken;
    private static Method get;
    private static boolean wide;

    public static boolean take() {
        if (changed) {
            changed = false;
            return true;
        }
        return false;
    }

    public static synchronized void start() {
        if (started || broken) {
            return;
        }
        started = true;
        final Thread t = new Thread(AudioDevice::run, "Apex-AudioDevice");
        t.setDaemon(true);
        t.start();
    }

    private static final boolean LINUX =
            System.getProperty("os.name", "").toLowerCase().contains("linux");
    private static boolean noPactl;

    private static String sinkName() {
        if (noPactl) {
            return null;
        }
        try {
            final Process p =
                    new ProcessBuilder("pactl", "get-default-sink")
                            .redirectErrorStream(true)
                            .start();
            if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            final java.io.BufferedReader r =
                    new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                    p.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
            final String out = r.readLine();
            return p.exitValue() == 0 && out != null && !out.trim().isEmpty() ? out.trim() : null;
        } catch (java.io.IOException e) {
            noPactl = true;
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String query() throws Exception {
        if (LINUX) {
            final String sink = sinkName();
            if (sink != null) {
                return "sink:" + sink;
            }
        }
        if (get == null) {
            final Class<?> c = Class.forName("org.lwjgl.openal.ALC10");
            try {
                get = c.getMethod("alcGetString", long.class, int.class);
                wide = true;
            } catch (NoSuchMethodException e) {
                get =
                        c.getMethod(
                                "alcGetString",
                                Class.forName("org.lwjgl.openal.ALCdevice"),
                                int.class);
            }
        }
        final Object dev = wide ? (Object) 0L : null;
        String s = (String) get.invoke(null, dev, DEFAULT_ALL);
        if (s == null || s.isEmpty()) {
            s = (String) get.invoke(null, dev, DEFAULT);
        }
        return s;
    }

    private static void run() {
        String base = null, pending = null;
        int errors = 0;
        for (; ; ) {
            try {
                Thread.sleep(3000L);
                final String now = query();
                errors = 0;
                if (now == null || now.isEmpty()) {
                    continue;
                }
                if (base == null) {
                    base = now;
                } else if (!now.equals(base)) {
                    if (now.equals(pending)) {
                        base = now;
                        pending = null;
                        changed = true;
                    } else {
                        pending = now;
                    }
                } else {
                    pending = null;
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                if (++errors > 5) {
                    broken = true;
                    return;
                }
            }
        }
    }
}
