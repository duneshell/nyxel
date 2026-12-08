package dev.apex.ui;

import dev.apex.ApexConfig;
import java.util.Arrays;

/**
 * {@code /nyxelparity}: vanilla is the reference. Draws the held view with the GPU entity path (the
 * {@code entityLegion} setting) on and off, which is vanilla's own entity renderers, and reports
 * how many pixels differ beyond what moves in the world (see {@link Diff}). Whole picture only: it
 * does not isolate an entity class.
 */
final class Parity {
    private Parity() {}

    static boolean command(String s) {
        if (!s.equalsIgnoreCase("/nyxelparity")) {
            return false;
        }
        Diff.start(Arrays.asList(ApexConfig.KEYS).indexOf("entityLegion"));
        return true;
    }
}
