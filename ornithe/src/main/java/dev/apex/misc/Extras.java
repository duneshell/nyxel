package dev.apex.misc;

import dev.apex.ApexConfig;

public final class Extras {
    private Extras() {}

    public static byte animKind(String name) {
        if (name == null) {
            return 5;
        }
        final String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("water")) {
            return 1;
        }
        if (n.contains("lava")) {
            return 2;
        }
        if (n.contains("fire")) {
            return 3;
        }
        if (n.contains("portal")) {
            return 4;
        }
        return 5;
    }

    public static boolean animAllowed(byte kind) {
        return ApexConfig.animAll;
    }

    public static boolean particleAllowed(int id) {
        return ApexConfig.particlesAll;
    }
}
