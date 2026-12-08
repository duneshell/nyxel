package dev.apex.terrain;

import java.nio.IntBuffer;
import java.util.Arrays;

public final class Mesh {
    public static final int SOLID = 0, CUTOUT_MIPPED = 1, CUTOUT = 2, TRANSLUCENT = 3, LAYERS = 4;
    public static final int FACINGS = 7, BUCKETS = LAYERS * FACINGS, WORDS = 16;
    public static final float SCALE = 2048.0F, BIAS = 4.0F;

    private int[][] data = new int[BUCKETS][];
    private int[] used = new int[BUCKETS];
    private int quads;

    public boolean gpuAllowed;
    public int[] gpuCells;
    public final int[] gpuFaces = new int[6];
    public boolean gpuAo, gpuMerge;
    public int conn = Visibility.ALL;
    public int animMask;

    public int quads() {
        return quads;
    }

    public void clear() {
        Arrays.fill(used, 0);
        quads = 0;
        gpuCells = null;
        Arrays.fill(gpuFaces, 0);
        conn = Visibility.ALL;
        animMask = 0;
    }

    public void push(IntBuffer raw, int vertexCount, int layer) {
        int p = 0;
        for (int q = vertexCount >> 2; q > 0; q--, p += 28) {
            final float x0 = Float.intBitsToFloat(raw.get(p)),
                    y0 = Float.intBitsToFloat(raw.get(p + 1)),
                    z0 = Float.intBitsToFloat(raw.get(p + 2));
            final float x1 = Float.intBitsToFloat(raw.get(p + 7)),
                    y1 = Float.intBitsToFloat(raw.get(p + 8)),
                    z1 = Float.intBitsToFloat(raw.get(p + 9));
            final float x2 = Float.intBitsToFloat(raw.get(p + 14)),
                    y2 = Float.intBitsToFloat(raw.get(p + 15)),
                    z2 = Float.intBitsToFloat(raw.get(p + 16));
            final float x3 = Float.intBitsToFloat(raw.get(p + 21)),
                    y3 = Float.intBitsToFloat(raw.get(p + 22)),
                    z3 = Float.intBitsToFloat(raw.get(p + 23));
            final int facing =
                    layer == TRANSLUCENT
                            ? 6
                            : facing(x2 - x0, y2 - y0, z2 - z0, x3 - x1, y3 - y1, z3 - z1);
            final int b = layer * FACINGS + facing;
            int[] d = data[b];
            final int at = used[b];
            if (d == null) {
                d = data[b] = new int[WORDS * 64];
            } else if (at + WORDS > d.length) {
                d = data[b] = Arrays.copyOf(d, d.length * 2);
            }
            used[b] = at + WORDS;
            animMask |=
                    AnimVis.mask(
                            uv(Float.intBitsToFloat(raw.get(p + 4))),
                            uv(Float.intBitsToFloat(raw.get(p + 5))));
            for (int v = 0; v < 4; v++) {
                final int s = p + v * 7, o = at + v * 4;
                final int light = raw.get(s + 6);
                d[o] =
                        enc(Float.intBitsToFloat(raw.get(s)))
                                | enc(Float.intBitsToFloat(raw.get(s + 1))) << 16;
                d[o + 1] =
                        enc(Float.intBitsToFloat(raw.get(s + 2)))
                                | Math.min(255, light & 0xFFFF) << 16
                                | Math.min(255, light >>> 16) << 24;
                d[o + 2] = raw.get(s + 3);
                d[o + 3] =
                        uv(Float.intBitsToFloat(raw.get(s + 4)))
                                | uv(Float.intBitsToFloat(raw.get(s + 5))) << 16;
            }
            quads++;
        }
    }

    private static int enc(float v) {
        final int e = Math.round((v + BIAS) * SCALE);
        return e < 0 ? 0 : Math.min(e, 65535);
    }

    private static int uv(float v) {
        final int e = Math.round(v * 65535.0F);
        return e < 0 ? 0 : Math.min(e, 65535);
    }

    static int facing(float ax, float ay, float az, float bx, float by, float bz) {
        final float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        final float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1.0e-9F) {
            return 6;
        }
        final float k = 0.9999F * len;
        if (nx >= k) return 0;
        if (ny >= k) return 1;
        if (nz >= k) return 2;
        if (-nx >= k) return 3;
        if (-ny >= k) return 4;
        if (-nz >= k) return 5;
        return 6;
    }

    public static final class Built {
        public final int[] words;
        public final int quads;
        public final int[] first = new int[BUCKETS], count = new int[BUCKETS];
        public int transFirst, transCount;
        public boolean transSheet;
        public int[] gpuCells;
        public final int[] gpuFaces = new int[6];
        public int gpuQuads;
        public boolean gpuAo, gpuMerge;
        public int conn = Visibility.ALL;
        public int animMask;

        Built(int quads) {
            this.quads = quads;
            this.words = new int[quads * WORDS];
        }
    }

    public Built finish(float camX, float camY, float camZ) {
        final int[][] part = new int[BUCKETS][];
        final int[] len = new int[BUCKETS];
        int total = 0;
        for (int b = 0; b < BUCKETS; b++) {
            final int layer = b / FACINGS, facing = b % FACINGS;
            if (used[b] > 0) {
                final int[] merged = new int[used[b]];
                len[b] =
                        layer == TRANSLUCENT
                                ? translucent(data[b], used[b], merged)
                                : facing < 6
                                        ? Merge.merge(data[b], used[b], facing, merged)
                                        : opaque(data[b], used[b], merged);
                part[b] = merged;
            } else {
                part[b] = data[b];
                len[b] = used[b];
            }
            total += len[b] / WORDS;
        }
        final Built out = new Built(total);
        out.conn = conn;
        out.animMask = animMask;
        int at = 0;
        for (int b = 0; b < BUCKETS; b++) {
            out.first[b] = at / WORDS;
            out.count[b] = len[b] / WORDS;
            if (len[b] > 0) {
                System.arraycopy(part[b], 0, out.words, at, len[b]);
                at += len[b];
            }
        }
        final int tb = TRANSLUCENT * FACINGS + 6;
        int gq = 0;
        for (int f = 0; f < 6; f++) {
            out.gpuFaces[f] = gpuFaces[f];
            gq += gpuFaces[f];
        }
        if (gq > 0 && gpuCells != null) {
            out.gpuCells = gpuCells;
            out.gpuQuads = gq;
            out.gpuAo = gpuAo;
            out.gpuMerge = gpuMerge;
        }
        out.transFirst = out.first[tb];
        out.transCount = out.count[tb];
        if (out.transCount > 1) {
            sort(out.words, out.transFirst * WORDS, out.transCount, camX, camY, camZ);
        }
        out.transSheet =
                out.transCount > 0 && sheet(out.words, out.transFirst * WORDS, out.transCount);
        return out;
    }

    private static int translucent(int[] in, int used, int[] out) {
        for (int i = 0; i < used; i += 4) {
            final int c = in[i + 2];
            out[i] = in[i];
            out[i + 1] = in[i + 1];
            out[i + 2] = (c & 0x00FFFFFF) | Merge.alphaCode(c >>> 24) << 24;
            out[i + 3] = in[i + 3];
        }
        return used;
    }

    private static int opaque(int[] in, int used, int[] out) {
        System.arraycopy(in, 0, out, 0, used);
        for (int i = 0; i < used; i += 4) {
            out[i + 2] |= 0xFF000000;
        }
        return used;
    }

    static boolean sheet(int[] w, int at, int n) {
        int axis = -1;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            final int o = at + i * WORDS;
            final float x0 = (w[o] & 0xFFFF) / SCALE,
                    y0 = (w[o] >>> 16) / SCALE,
                    z0 = (w[o + 1] & 0xFFFF) / SCALE;
            final float x1 = (w[o + 4] & 0xFFFF) / SCALE - x0,
                    y1 = (w[o + 4] >>> 16) / SCALE - y0,
                    z1 = (w[o + 5] & 0xFFFF) / SCALE - z0;
            final float x2 = (w[o + 8] & 0xFFFF) / SCALE - x0,
                    y2 = (w[o + 8] >>> 16) / SCALE - y0,
                    z2 = (w[o + 9] & 0xFFFF) / SCALE - z0;
            final float nx = y1 * z2 - z1 * y2, ny = z1 * x2 - x1 * z2, nz = x1 * y2 - y1 * x2;
            final float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
            final int a = ax >= ay && ax >= az ? 0 : ay >= az ? 1 : 2;
            final float comp = a == 0 ? nx : a == 1 ? ny : nz;
            if (comp == 0.0F) {
                continue;
            }
            if (axis < 0) {
                axis = a;
            } else if (a != axis) {
                return false;
            }
            final float d = a == 0 ? x0 : a == 1 ? y0 : z0;
            lo = Math.min(lo, d);
            hi = Math.max(hi, d);
            if (hi - lo > 1.0F) {
                return false;
            }
        }
        return true;
    }

    public static void sort(int[] w, int at, int n, float cx, float cy, float cz) {
        final long[] key = new long[n];
        for (int i = 0; i < n; i++) {
            final int o = at + i * WORDS;
            float x = 0, y = 0, z = 0;
            for (int v = 0; v < 4; v++) {
                x += (w[o + v * 4] & 0xFFFF) / SCALE - BIAS;
                y += (w[o + v * 4] >>> 16) / SCALE - BIAS;
                z += (w[o + v * 4 + 1] & 0xFFFF) / SCALE - BIAS;
            }
            x = x * 0.25F - cx;
            y = y * 0.25F - cy;
            z = z * 0.25F - cz;
            key[i] = (long) Float.floatToIntBits(x * x + y * y + z * z) << 32 | i;
        }
        Arrays.sort(key);
        final int[] copy = Arrays.copyOfRange(w, at, at + n * WORDS);
        for (int i = 0; i < n; i++) {
            System.arraycopy(copy, (int) key[n - 1 - i] * WORDS, w, at + i * WORDS, WORDS);
        }
    }
}
