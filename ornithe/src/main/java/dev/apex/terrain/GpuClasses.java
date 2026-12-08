package dev.apex.terrain;

import java.util.Arrays;

public final class GpuClasses {
    private GpuClasses() {}

    public static final int TEMPLATE = 32;
    public static final int CLASS_WORDS = 6 * 2 * TEMPLATE;
    public static final int F_PRESENT = 1, F_TINT = 2, F_SMOOTH = 4;
    public static final int F_MERGE = 8, F_UONA = 16;

    private static final Object LOCK = new Object();
    private static int[] table = new int[CLASS_WORDS * 64];
    private static byte[] faces = new byte[6 * 64];
    private static byte[] mergeable = new byte[6 * 64];
    private static int count = 1;
    private static volatile int version;

    public static int register(int[] tpl) {
        synchronized (LOCK) {
            final int id = count++;
            if ((id + 1) * CLASS_WORDS > table.length) {
                table = Arrays.copyOf(table, table.length * 2);
            }
            if ((id + 1) * 6 > faces.length) {
                faces = Arrays.copyOf(faces, faces.length * 2);
                mergeable = Arrays.copyOf(mergeable, faces.length);
            }
            System.arraycopy(tpl, 0, table, id * CLASS_WORDS, CLASS_WORDS);
            for (int d = 0; d < 6; d++) {
                int n = 0;
                for (int s = 0; s < 2; s++) {
                    if ((tpl[(d * 2 + s) * TEMPLATE + 28] & F_PRESENT) != 0) {
                        n++;
                    }
                }
                faces[id * 6 + d] = (byte) n;
                mergeable[id * 6 + d] = 0;
                final int base = id * CLASS_WORDS + d * 2 * TEMPLATE;
                table[base + 28] &= ~(F_MERGE | F_UONA);
                if (n == 1 && (tpl[d * 2 * TEMPLATE + 28] & F_PRESENT) != 0) {
                    final int info = mergeInfo(tpl, d * 2 * TEMPLATE, d);
                    if (info >= 0) {
                        mergeable[id * 6 + d] = 1;
                        table[base + 28] |= F_MERGE | ((info & 1) != 0 ? F_UONA : 0);
                    }
                }
            }
            version++;
            return id;
        }
    }

    public static int quads(int cls, int d) {
        synchronized (LOCK) {
            return faces[cls * 6 + d];
        }
    }

    public static boolean tinted(int cls) {
        synchronized (LOCK) {
            for (int s = 0; s < 12; s++) {
                if ((table[cls * CLASS_WORDS + s * TEMPLATE + 28] & F_TINT) != 0) {
                    return true;
                }
            }
            return false;
        }
    }

    private static int mergeInfo(int[] tpl, int at, int d) {
        final int[] w = new int[16];
        for (int v = 0; v < 4; v++) {
            final int t = at + v * 7;
            w[v * 4] =
                    enc(Float.intBitsToFloat(tpl[t])) | enc(Float.intBitsToFloat(tpl[t + 1])) << 16;
            w[v * 4 + 1] = enc(Float.intBitsToFloat(tpl[t + 2]));
            w[v * 4 + 2] = tpl[t + 3];
            w[v * 4 + 3] =
                    encUv(Float.intBitsToFloat(tpl[t + 4]))
                            | encUv(Float.intBitsToFloat(tpl[t + 5])) << 16;
        }
        final int n = d >> 1;
        return Merge.info(w, n == 0 ? 1 : n == 1 ? 2 : 0, n == 2 ? 2 : 0, n == 0 ? 2 : 1);
    }

    private static int enc(float v) {
        return (int)
                Math.max(0f, Math.min(65535f, (float) Math.floor((v + 4.0f) * 2048.0f + 0.5f)));
    }

    private static int encUv(float v) {
        return (int) Math.max(0f, Math.min(65535f, (float) Math.floor(v * 65535.0f + 0.5f)));
    }

    public static byte[] faceTable() {
        synchronized (LOCK) {
            return Arrays.copyOf(faces, count * 6);
        }
    }

    public static byte[] mergeTable() {
        synchronized (LOCK) {
            return Arrays.copyOf(mergeable, count * 6);
        }
    }

    static int version() {
        return version;
    }

    static int count() {
        synchronized (LOCK) {
            return count;
        }
    }

    static int[] snapshot(int[] intoCount) {
        synchronized (LOCK) {
            intoCount[0] = count;
            return Arrays.copyOf(table, count * CLASS_WORDS);
        }
    }
}
