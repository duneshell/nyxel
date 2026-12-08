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
        if (drv.startsWith("native")) {
            out.append("; Mesa GL thread: ")
                    .append(drv.equals("native") ? "on" : "off")
                    .append(" (set with the driver path)");
        } else if (drv.equals("zink")
                || "zink".equalsIgnoreCase(System.getenv("MESA_LOADER_DRIVER_OVERRIDE"))
                || "zink".equalsIgnoreCase(System.getenv("GALLIUM_DRIVER"))
                || "true".equalsIgnoreCase(System.getProperty("nyxel.zink"))) {
            out.append("Mesa GL thread: not requested on Zink");
            if (!"false".equalsIgnoreCase(System.getProperty("nyxel.zink.descriptors"))
                    && !"false".equalsIgnoreCase(cfg("gl.zinkDescriptors"))) {
                out.append("; ").append(env("ZINK_DESCRIPTORS", "db", "Zink descriptor buffer"));
            }
        } else {
            out.append(one("mesa_glthread", "Mesa GL thread"));
        }
        out.append("; ").append(one("__GL_THREADED_OPTIMIZATIONS", "NVIDIA threaded optimisation"));
        if (drv.equals("zink")
                && System.getenv("MESA_LOADER_DRIVER_OVERRIDE") == null
                && !"true".equalsIgnoreCase(System.getProperty("nyxel.zink"))
                && System.getenv("GALLIUM_DRIVER") == null) {
            out.append("; ")
                    .append(
                            putenvFfm("MESA_LOADER_DRIVER_OVERRIDE=zink") == null
                                    ? "Zink: could not reach libc putenv"
                                    : "Zink requested for this path (MESA_LOADER_DRIVER_OVERRIDE=zink)");
        }
        if ("true".equalsIgnoreCase(System.getProperty("nyxel.zink"))) {
            final String own = System.getenv("MESA_LOADER_DRIVER_OVERRIDE");
            out.append("; ")
                    .append(
                            own != null
                                    ? "Zink left alone: MESA_LOADER_DRIVER_OVERRIDE="
                                            + own
                                            + " was set by you"
                                    : putenvFfm("MESA_LOADER_DRIVER_OVERRIDE=zink") == null
                                            ? "Zink: could not reach libc putenv"
                                            : "Zink requested (MESA_LOADER_DRIVER_OVERRIDE=zink)");
        }
        final boolean zink =
                !drv.startsWith("native")
                        && ("zink".equalsIgnoreCase(System.getenv("MESA_LOADER_DRIVER_OVERRIDE"))
                                || drv.equals("zink")
                                || "zink".equalsIgnoreCase(System.getenv("GALLIUM_DRIVER"))
                                || "true".equalsIgnoreCase(System.getProperty("nyxel.zink")));
        final String pm =
                System.getProperty("nyxel.present", "default")
                        .trim()
                        .toLowerCase(java.util.Locale.ROOT);
        if (zink && !pm.equals("default")) {
            out.append("; ")
                    .append(
                            env(
                                    "MESA_VK_WSI_PRESENT_MODE",
                                    pm.equals("immediate") ? "immediate" : "mailbox",
                                    "Zink present mode"));
            mailbox =
                    !pm.equals("immediate")
                            && (System.getenv("MESA_VK_WSI_PRESENT_MODE") == null
                                    || "mailbox"
                                            .equalsIgnoreCase(
                                                    System.getenv("MESA_VK_WSI_PRESENT_MODE")));
            out.append("; ")
                    .append(
                            env(
                                    "vk_x11_override_min_image_count",
                                    "4",
                                    "Vulkan X11 swap chain images"));
        }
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
            final boolean a = putenvFfm("MESA_LOADER_DRIVER_OVERRIDE") != null,
                    b = putenvFfm("LIBGL_KOPPER_DRI2") != null;
            final boolean c =
                    putenvFfm("mesa_glthread=" + (drv.equals("native") ? "true" : "false")) != null;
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

    private static String env(String name, String value, String what) {
        final String own = System.getenv(name);
        if (own != null) {
            return what + " left alone: " + name + "=" + own + " was set by you";
        }
        final String how = putenvFfm(name + "=" + value);
        return how == null
                ? what + ": could not reach libc putenv, nothing changed"
                : what + ": " + name + "=" + value + " (set before the GL context)";
    }

    private static String one(String name, String what) {
        final String own = System.getenv(name);
        if (own != null) {
            return what + " left alone: " + name + "=" + own + " was set by you";
        }
        final String how = putenvFfm(name + "=" + EnvDefaults.value(name));
        return how == null
                ? what + ": could not reach libc putenv on this Java, nothing changed"
                : what + " requested (" + name + " set before the GL context, via " + how + ")";
    }

    private static String putenvFfm(String kv) {
        try {
            final Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
            final Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            final Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
            final Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            final Class<?> descC = Class.forName("java.lang.foreign.FunctionDescriptor");
            final Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
            final Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");
            final Class<?> arenaC = Class.forName("java.lang.foreign.Arena");

            final Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            final Object lookup = linkerC.getMethod("defaultLookup").invoke(linker);
            final java.util.Optional<?> sym =
                    (java.util.Optional<?>)
                            lookupC.getMethod("find", String.class).invoke(lookup, "putenv");
            if (!sym.isPresent()) {
                return null;
            }
            final Object jInt = valueC.getField("JAVA_INT").get(null);
            final Object addr = valueC.getField("ADDRESS").get(null);
            final Object layouts = java.lang.reflect.Array.newInstance(layoutC, 1);
            java.lang.reflect.Array.set(layouts, 0, addr);
            final Object desc =
                    descC.getMethod("of", layoutC, layouts.getClass()).invoke(null, jInt, layouts);
            final Object noOpts = java.lang.reflect.Array.newInstance(optC, 0);
            final java.lang.invoke.MethodHandle h =
                    (java.lang.invoke.MethodHandle)
                            linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass())
                                    .invoke(linker, sym.get(), desc, noOpts);

            final Class<?> allocC = Class.forName("java.lang.foreign.SegmentAllocator");
            final Object arena = arenaC.getMethod("global").invoke(null);
            Object str;
            try {
                str = allocC.getMethod("allocateFrom", String.class).invoke(arena, kv);
            } catch (NoSuchMethodException old) {
                str = allocC.getMethod("allocateUtf8String", String.class).invoke(arena, kv);
            }
            final int r = (Integer) h.invokeWithArguments(str);
            return r == 0 ? "Java foreign function API" : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
