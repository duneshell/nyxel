package dev.apex.ui;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import java.util.Arrays;

/**
 * {@code /nyxeldiff <key>}: draws the held view with the {@link ApexConfig} toggle {@code key} as
 * it is, then flipped, then as it is again, and compares the pictures. First against third is the
 * noise floor (what moves in the world); a pixel counts when first and second differ there and
 * first and third do not. The setting is put back (and not saved). Saves the two pictures and the
 * difference to {@code config/nyxel-shots}. Nothing runs while idle.
 */
final class Diff {
    private Diff() {}

    private static final int LIMIT = 4; // per-channel difference that counts
    private static int key = -1, phase, wait;
    private static final byte[][] pic = new byte[3][];

    static boolean active() {
        return key >= 0;
    }

    static boolean command(String s) {
        final String[] a = s.split("\\s+");
        if (!a[0].equalsIgnoreCase("/nyxeldiff")) {
            return false;
        }
        final int k = a.length > 1 ? Arrays.asList(ApexConfig.KEYS).indexOf(a[1]) : -1;
        if (k < 0) {
            Apex.LOG.info("diff: /nyxeldiff <{}>", String.join("|", ApexConfig.KEYS));
        } else {
            start(k);
        }
        return true;
    }

    static void start(int k) {
        if (active() || !Shot.hold()) {
            Apex.LOG.info("diff: needs a loaded world and no other run");
            return;
        }
        key = k;
        phase = 0;
        wait = Shot.SETTLE;
    }

    /** Before the swap, once per frame. */
    static void frame() {
        if (key < 0 || --wait > 0) {
            return;
        }
        pic[phase++] = Shot.grab();
        if (phase < 3) {
            ApexConfig.toggle(key); // flip for the second picture, back for the third
            wait = Shot.SETTLE;
            return;
        }
        final int n = Shot.w * Shot.h;
        long noise = 0, real = 0;
        final byte[] mark = new byte[n];
        for (int i = 0; i < n; i++) {
            final boolean ab = differs(pic[0], pic[1], i), aa = differs(pic[0], pic[2], i);
            noise += aa ? 1 : 0;
            if (ab && !aa) {
                real++;
                mark[i] = 1;
            }
        }
        final String stamp = ApexConfig.KEYS[key] + "_" + System.currentTimeMillis();
        Shot.save(pic[0], null, stamp + "_a");
        Shot.save(pic[1], null, stamp + "_b");
        Shot.save(pic[0], mark, stamp + "_difference");
        Apex.LOG.info(
                "diff {}: {}x{}, moving things differ at {} pixels, flipping it at {} more ({} %); saved config/nyxel-shots/{}_*",
                ApexConfig.KEYS[key],
                Shot.w,
                Shot.h,
                noise,
                real,
                String.format("%.3f", 100.0 * real / n),
                stamp);
        Shot.release();
        key = -1;
        Arrays.fill(pic, null);
    }

    private static boolean differs(byte[] a, byte[] b, int px) {
        final int o = px * 4;
        for (int c = 0; c < 3; c++) {
            if (Math.abs((a[o + c] & 255) - (b[o + c] & 255)) > LIMIT) {
                return true;
            }
        }
        return false;
    }
}
