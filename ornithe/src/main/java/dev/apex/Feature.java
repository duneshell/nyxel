package dev.apex;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * One switchable subsystem. A feature is live unless it was turned off with {@code
 * -Dnyxel.off=TERRAIN,LEGION} (any case), disabled for one launch by {@link SessionLock} after a
 * crash, or has failed at run time ({@link #fail}). Thread: any.
 */
public enum Feature {
    HITCHLESS,
    TERRAIN,
    LEGION,
    NET_LERP,
    CULL;

    /**
     * The build in which this feature was introduced or last changed; a crash disables the features
     * whose build is the current one.
     */
    public final String since = Apex.BUILD;

    private volatile boolean dead;
    private volatile boolean launchOff;
    private volatile String failure;

    public boolean live() {
        return !dead && !launchOff && !offByProperty(System.getProperty("nyxel.off", ""), this);
    }

    /** Disables the feature for the rest of the session and logs the first failure once. */
    public void fail(Throwable t) {
        if (!dead) {
            dead = true;
            failure = String.valueOf(t);
            org.apache.logging.log4j.LogManager.getLogger("Nyxel")
                    .warn("{} disabled, falling back to vanilla", this, t);
        }
    }

    public void disableForLaunch() {
        launchOff = true;
    }

    public static boolean offByProperty(String list, Feature f) {
        for (String n : list.split(",")) {
            if (n.trim().toUpperCase(Locale.ROOT).equals(f.name())) {
                return true;
            }
        }
        return false;
    }

    public String status() {
        return name()
                + ": "
                + (dead
                        ? "failed (" + failure + ")"
                        : launchOff
                                ? "off for this launch (the last session crashed)"
                                : offByProperty(System.getProperty("nyxel.off", ""), this)
                                        ? "off (-Dnyxel.off)"
                                        : "live");
    }

    public static Set<String> names(Iterable<Feature> fs) {
        final Set<String> out = new TreeSet<>();
        for (Feature f : fs) {
            out.add(f.name());
        }
        return out;
    }
}
