package dev.apex;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

public final class Overdrive implements PreLaunchEntrypoint {
    public static String status = "not run";
    public static volatile boolean mailbox;

    @Override
    public void onPreLaunch() {
        try {
            dev.apex.mixin.GlHookPlugin.install();
        } catch (Throwable t) {
        }
        try {
            status = request();
        } catch (Throwable t) {
            status = "failed (" + t + "), the game runs as before";
        }
    }

    private static boolean enabled() {
        final File f = new File("config/nyxel.properties");
        if (!f.isFile()) {
            return true;
        }
        final Properties p = new Properties();
        try (InputStream in = new FileInputStream(f)) {
            p.load(in);
        } catch (Exception e) {
            return true;
        }
        return !"false".equalsIgnoreCase(p.getProperty("gl.overdrive", "true").trim());
    }

    private static String cfg(String key) {
        final java.io.File f = new java.io.File("config/nyxel.properties");
        if (f.isFile()) {
            try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                final java.util.Properties p = new java.util.Properties();
                p.load(in);
                final String v = p.getProperty(key);
                return v == null ? null : v.trim();
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static String request() {
        if (!System.getProperty("os.name", "")
                .toLowerCase(java.util.Locale.ROOT)
                .contains("linux")) {
            return "not Linux, nothing to do";
        }
        if (!enabled()) {
            return "off (gl.overdrive=false)";
        }
        final StringBuilder out = new StringBuilder();
        final String drv = driverStep(out);
        final dev.apex.compat.Workarounds.Inputs in = new dev.apex.compat.Workarounds.Inputs();
        in.vendor =
                dev.apex.compat.Workarounds.detectVendor(java.nio.file.Paths.get("/sys/class/drm"));
        in.path = drv;
        final java.util.Map<String, String> user = new java.util.HashMap<>();
        for (dev.apex.compat.Reference r : dev.apex.compat.Reference.values()) {
            if (System.getenv(r.env) != null) {
                user.put(r.env, System.getenv(r.env));
            }
            if (!r.enabledByUser()) {
                in.disabledByUser.add(r);
            }
        }
        for (String n : new String[] {"MESA_LOADER_DRIVER_OVERRIDE", "GALLIUM_DRIVER"}) {
            if (System.getenv(n) != null) {
                user.put(n, System.getenv(n));
            }
        }
        in.userEnv = user;
        in.zinkProperty = "true".equalsIgnoreCase(System.getProperty("nyxel.zink"));
        in.zinkDescriptors =
                !"false".equalsIgnoreCase(System.getProperty("nyxel.zink.descriptors"))
                        && !"false".equalsIgnoreCase(cfg("gl.zinkDescriptors"));
        in.presentMode =
                System.getProperty("nyxel.present", "default")
                        .trim()
                        .toLowerCase(java.util.Locale.ROOT);
        if (drv.startsWith("native")) {
            out.append("; Mesa GL thread: ")
                    .append(drv.equals("native") ? "on" : "off")
                    .append(" (set with the driver path)");
        }
        final java.util.Set<dev.apex.compat.Reference> applied =
                java.util.EnumSet.noneOf(dev.apex.compat.Reference.class);
        for (dev.apex.compat.Workarounds.Step st : dev.apex.compat.Workarounds.decide(in)) {
            out.append("; ");
            if (st.ref == dev.apex.compat.Reference.ZINK_PRESENT_MODE) {
                mailbox =
                        !st.value.equals("immediate")
                                && (st.leftAlone == null
                                        || "mailbox".equalsIgnoreCase(st.leftAlone));
            }
            if (st.leftAlone != null) {
                out.append(st.ref)
                        .append(" left alone: ")
                        .append(st.ref.env)
                        .append('=')
                        .append(st.leftAlone)
                        .append(" was set by you");
                continue;
            }
            final String how = dev.apex.compat.NativeEnv.put(st.ref.env + "=" + st.value);
            if (how == null) {
                out.append(st.ref).append(": could not reach libc putenv, nothing changed");
                continue;
            }
            applied.add(st.ref);
            out.append(st.ref)
                    .append(": ")
                    .append(st.ref.env)
                    .append('=')
                    .append(st.value)
                    .append(" (set before the GL context)");
        }
        dev.apex.compat.Workarounds.record(applied);
        return out.toString();
    }

    private static String configuredDriver() {
        final String prop = System.getProperty("nyxel.driver");
        if (prop != null) {
            return prop.trim().toLowerCase(java.util.Locale.ROOT);
        }
        final File f = new File("config/nyxel.properties");
        if (f.isFile()) {
            final Properties p = new Properties();
            try (InputStream in = new FileInputStream(f)) {
                p.load(in);
                final String v =
                        p.getProperty("gl.driver", "auto")
                                .trim()
                                .toLowerCase(java.util.Locale.ROOT);
                return v.equals("native") || v.equals("zink") || v.equals("measure") ? v : "auto";
            } catch (Exception ignored) {
            }
        }
        return "auto";
    }

    private static String driverStep(StringBuilder out) {
        final String mode = configuredDriver();
        if (mode.equals("auto")) {
            final String launched =
                    "zink".equalsIgnoreCase(System.getenv("MESA_LOADER_DRIVER_OVERRIDE"))
                            ? "zink"
                            : "native";
            DriverPath.active = launched;
            DriverPath.why =
                    "as launched (gl.driver=auto; gl.driver=measure compares the paths over three starts)";
            out.append("driver path: ").append(launched).append(", as launched (gl.driver=auto)");
            return launched;
        }
        final String drv = DriverPath.choose(mode, Apex.BUILD);
        if (drv.startsWith("native")) {
            final boolean a = dev.apex.compat.NativeEnv.put("MESA_LOADER_DRIVER_OVERRIDE") != null,
                    b = dev.apex.compat.NativeEnv.put("LIBGL_KOPPER_DRI2") != null;
            final boolean c =
                    dev.apex.compat.NativeEnv.put(
                                    "mesa_glthread=" + (drv.equals("native") ? "true" : "false"))
                            != null;
            out.append("driver path: ")
                    .append(drv)
                    .append(" (gl.driver=")
                    .append(mode)
                    .append("; Zink variables ")
                    .append(a && b ? "removed" : "could not be removed")
                    .append(c ? "" : ", Mesa GL thread setting failed")
                    .append("): ")
                    .append(DriverPath.why);
        } else {
            out.append("driver path: ")
                    .append(drv)
                    .append(" (gl.driver=")
                    .append(mode)
                    .append("): ")
                    .append(DriverPath.why);
        }
        return drv;
    }
}
