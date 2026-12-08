package dev.apex;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

public final class DriverPath {
    private DriverPath() {}

    public static final String[] ALL = {"zink", "native", "native-nothread"};
    private static final File FILE = new File("config/nyxel-driver.properties");

    public static volatile String active = "zink", why = "not decided";

    static Properties load() {
        final Properties p = new Properties();
        if (FILE.isFile()) {
            try (InputStream in = new FileInputStream(FILE)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        return p;
    }

    static void save(Properties p) {
        try {
            FILE.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(FILE)) {
                p.store(
                        out,
                        "Nyxel driver path measurements (written by gl.driver=auto; delete to measure again)");
            }
        } catch (Exception ignored) {
        }
    }

    private static boolean allowed(String mode, String c) {
        return mode.equals("auto")
                || mode.equals("measure")
                || (mode.equals("zink") ? c.equals("zink") : !c.equals("zink"));
    }

    public static String choose(String mode, String build) {
        final Properties p = load();
        final String pend = p.getProperty("pending", "").trim();
        if (!pend.isEmpty()) {
            p.setProperty(
                    "failed." + pend,
                    "the start before it did not reach a world (no GL context, or a crash)");
            p.remove("pending");
        }
        if (!build.equals(p.getProperty("build", build))) {
            for (final String c : ALL) {
                p.remove("failed." + c);
            }
        }
        p.remove("signature");
        if (!"2".equals(p.getProperty("format"))) {
            for (final String c : ALL) {
                p.remove("score." + c);
                p.remove("detail." + c);
            }
            p.setProperty("format", "2");
        }
        p.setProperty("build", build);
        String pick = null, reason = "";
        int open = 0;
        for (final String c : ALL) {
            if (allowed(mode, c) && p.getProperty("failed." + c) == null) {
                open++;
            }
        }
        if (open == 0) {
            pick = "zink";
            reason = "no other path is usable";
        } else if (open == 1) {
            for (final String c : ALL) {
                if (allowed(mode, c) && p.getProperty("failed." + c) == null) {
                    pick = c;
                }
            }
            reason = "the only path left";
        } else {
            for (final String c : ALL) {
                if (allowed(mode, c)
                        && p.getProperty("failed." + c) == null
                        && p.getProperty("score." + c) == null) {
                    pick = c;
                    reason = "no measurement yet, this start measures it";
                    break;
                }
            }
            if (pick == null) {
                double best = Double.MAX_VALUE;
                final StringBuilder sb = new StringBuilder();
                for (final String c : ALL) {
                    if (allowed(mode, c) && p.getProperty("failed." + c) == null) {
                        final double s = Double.parseDouble(p.getProperty("score." + c));
                        sb.append(c).append(' ').append(String.format("%.3f", s)).append(" ms; ");
                        if (s < best) {
                            best = s;
                            pick = c;
                        }
                    }
                }
                reason = "measured: " + sb + "the lowest score wins";
            }
        }
        for (final String c : ALL) {
            final String f = p.getProperty("failed." + c);
            if (f != null && allowed(mode, c)) {
                reason += "; " + c + " failed (" + f + ")";
            }
        }
        p.setProperty("pending", pick);
        save(p);
        active = pick;
        why = reason;
        return pick;
    }

    public static void record(
            String signature,
            double score,
            double avgMs,
            double p99Ms,
            double gpuMs,
            double skyMs,
            boolean glErrors) {
        final Properties p = load();
        final String key = "signature." + active, old = p.getProperty(key);
        if (old != null && !old.equals(signature)) {
            for (final String c : ALL) {
                p.remove("score." + c);
                p.remove("failed." + c);
            }
        }
        p.setProperty(key, signature);
        p.remove("pending");
        if (glErrors) {
            p.setProperty("failed." + active, "the driver reported GL errors during the check");
        } else {
            p.setProperty("score." + active, String.format(java.util.Locale.ROOT, "%.4f", score));
            p.setProperty(
                    "detail." + active,
                    String.format(
                            java.util.Locale.ROOT,
                            "frame avg %.3f ms, p99 %.3f ms, terrain GPU %.3f ms, empty sky %.3f ms",
                            avgMs,
                            p99Ms,
                            gpuMs,
                            skyMs));
        }
        save(p);
    }
}
