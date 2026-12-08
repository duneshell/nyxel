package dev.apex;

/** Value Overdrive puts into a driver environment variable before the GL context exists. Not GL. */
final class EnvDefaults {
    private EnvDefaults() {}

    /**
     * NVIDIA's threaded optimisation crashes or slows Minecraft (Sodium #1486), so it is forced
     * off, never on.
     */
    static String value(String name) {
        return name.startsWith("mesa")
                ? "true"
                : name.equals("__GL_THREADED_OPTIMIZATIONS") ? "0" : "1";
    }
}
