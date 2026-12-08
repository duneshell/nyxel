package dev.apex.compat;

/**
 * Driver workarounds. Each entry names the environment variable Nyxel sets before the GL context
 * exists, and documents the bug, who is affected, the evidence, and what Nyxel does instead.
 * Override with {@code -Dnyxel.workaround.<name>=false} (lower case, e.g. {@code
 * nyxel.workaround.nvidia_threaded_optimizations_broken=false}).
 */
public enum Reference {
    /**
     * NVIDIA's threaded GL optimisation is the top documented cause of crashes and severe slowdowns
     * with Minecraft (Sodium issue #1486). Affects the proprietary NVIDIA driver on Linux. Nyxel
     * never sets {@code __GL_THREADED_OPTIMIZATIONS=1}; it sets 0 unless the user set it. It may
     * only be re-enabled with a measured NVIDIA gain (docs/DECISIONS.md).
     */
    NVIDIA_THREADED_OPTIMIZATIONS_BROKEN("__GL_THREADED_OPTIMIZATIONS", "0"),
    /**
     * Mesa's GL thread moves driver work to a second thread: measured gain on native Mesa (PATCHES
     * item 11); Zink does not use it.
     */
    MESA_GLTHREAD("mesa_glthread", "true"),
    /**
     * Zink with descriptor buffers (ZINK_DESCRIPTORS=db): fewer descriptor updates. Not measured by
     * this audit.
     */
    ZINK_DESCRIPTOR_BUFFER("ZINK_DESCRIPTORS", "db"),
    /**
     * The user asked for the Zink path (gl.driver=zink or -Dnyxel.zink=true): Mesa needs
     * MESA_LOADER_DRIVER_OVERRIDE=zink at launch.
     */
    ZINK_REQUEST("MESA_LOADER_DRIVER_OVERRIDE", "zink"),
    /**
     * Zink present mode (-Dnyxel.present=mailbox|immediate); the default leaves Mesa's choice. Not
     * measured by this audit.
     */
    ZINK_PRESENT_MODE("MESA_VK_WSI_PRESENT_MODE", null),
    /**
     * Four swap chain images on X11 under Zink, so mailbox does not stall. Not measured by this
     * audit.
     */
    VK_X11_IMAGE_COUNT("vk_x11_override_min_image_count", "4");

    public final String env;

    /** Value, or null when it depends on a setting. */
    public final String value;

    Reference(String env, String value) {
        this.env = env;
        this.value = value;
    }

    public boolean enabledByUser() {
        return !"false"
                .equalsIgnoreCase(
                        System.getProperty(
                                "nyxel.workaround." + name().toLowerCase(java.util.Locale.ROOT)));
    }
}
