package dev.apex.compat;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which driver workarounds apply, from plain inputs (so it is testable), and remembers what
 * was applied. The rest of the code only calls {@link #on}. Thread: the decision runs once in the
 * pre-launch entrypoint; {@code on} is read from any thread.
 */
public final class Workarounds {
    private Workarounds() {}

    public enum Vendor {
        NVIDIA,
        AMD,
        INTEL,
        UNKNOWN
    }

    /** What the decision needs: nothing is read from the process here. */
    public static final class Inputs {
        public Vendor vendor = Vendor.UNKNOWN;

        /** "native", "native-noglthread" or "zink": the driver path chosen (Overdrive). */
        public String path = "native";

        /** The user's environment (name to value) for the variables below. */
        public Map<String, String> userEnv = Map.of();

        public boolean zinkProperty;
        public boolean zinkDescriptors = true;

        /** "default", "mailbox" or "immediate". */
        public String presentMode = "default";

        public Set<Reference> disabledByUser = EnumSet.noneOf(Reference.class);
    }

    /**
     * One decided step: set {@code env}={@code value}, or leave it alone because the user set it.
     */
    public static final class Step {
        public final Reference ref;
        public final String value;
        public final String leftAlone;

        Step(Reference ref, String value, String leftAlone) {
            this.ref = ref;
            this.value = value;
            this.leftAlone = leftAlone;
        }
    }

    private static volatile Set<Reference> applied = EnumSet.noneOf(Reference.class);

    public static boolean on(Reference r) {
        return applied.contains(r);
    }

    public static void record(Set<Reference> r) {
        applied = r.isEmpty() ? EnumSet.noneOf(Reference.class) : EnumSet.copyOf(r);
    }

    public static List<Step> decide(Inputs in) {
        final List<Step> out = new ArrayList<>();
        final boolean nativePath = in.path.startsWith("native");
        final boolean zink =
                !nativePath
                        && (in.path.equals("zink")
                                || "zink"
                                        .equalsIgnoreCase(
                                                in.userEnv.get("MESA_LOADER_DRIVER_OVERRIDE"))
                                || "zink".equalsIgnoreCase(in.userEnv.get("GALLIUM_DRIVER"))
                                || in.zinkProperty);
        if (zink) {
            if (in.zinkDescriptors) {
                add(
                        out,
                        in,
                        Reference.ZINK_DESCRIPTOR_BUFFER,
                        Reference.ZINK_DESCRIPTOR_BUFFER.value);
            }
        } else if (!nativePath) {
            add(out, in, Reference.MESA_GLTHREAD, Reference.MESA_GLTHREAD.value);
        }
        if (in.vendor == Vendor.NVIDIA || in.vendor == Vendor.UNKNOWN) {
            add(
                    out,
                    in,
                    Reference.NVIDIA_THREADED_OPTIMIZATIONS_BROKEN,
                    Reference.NVIDIA_THREADED_OPTIMIZATIONS_BROKEN.value);
        }
        if (in.zinkProperty
                || in.path.equals("zink")
                        && !in.userEnv.containsKey("MESA_LOADER_DRIVER_OVERRIDE")
                        && !in.userEnv.containsKey("GALLIUM_DRIVER")) {
            add(out, in, Reference.ZINK_REQUEST, Reference.ZINK_REQUEST.value);
        }
        if (zink && !in.presentMode.equals("default")) {
            add(
                    out,
                    in,
                    Reference.ZINK_PRESENT_MODE,
                    in.presentMode.equals("immediate") ? "immediate" : "mailbox");
            add(out, in, Reference.VK_X11_IMAGE_COUNT, Reference.VK_X11_IMAGE_COUNT.value);
        }
        return out;
    }

    private static void add(List<Step> out, Inputs in, Reference r, String value) {
        if (in.disabledByUser.contains(r)) {
            return;
        }
        final String own = in.userEnv.get(r.env);
        out.add(new Step(r, value, own));
    }

    /**
     * The GPU vendor from /sys/class/drm (readable before a GL context exists); UNKNOWN when it
     * cannot be read.
     */
    public static Vendor detectVendor(java.nio.file.Path drm) {
        final java.util.Set<Vendor> found = EnumSet.noneOf(Vendor.class);
        try (java.util.stream.Stream<java.nio.file.Path> cards = java.nio.file.Files.list(drm)) {
            for (java.nio.file.Path c : (Iterable<java.nio.file.Path>) cards::iterator) {
                final java.nio.file.Path v = c.resolve("device/vendor");
                if (c.getFileName().toString().matches("card\\d+")
                        && java.nio.file.Files.isReadable(v)) {
                    final String id =
                            new String(
                                            java.nio.file.Files.readAllBytes(v),
                                            java.nio.charset.StandardCharsets.UTF_8)
                                    .trim();
                    found.add(
                            id.equals("0x10de")
                                    ? Vendor.NVIDIA
                                    : id.equals("0x1002")
                                            ? Vendor.AMD
                                            : id.equals("0x8086") ? Vendor.INTEL : Vendor.UNKNOWN);
                }
            }
        } catch (java.io.IOException e) {
            return Vendor.UNKNOWN;
        }
        // Hybrid laptops list two GPUs; NVIDIA wins because its workaround is the one that must not
        // be missed.
        return found.contains(Vendor.NVIDIA)
                ? Vendor.NVIDIA
                : found.size() == 1 ? found.iterator().next() : Vendor.UNKNOWN;
    }
}
