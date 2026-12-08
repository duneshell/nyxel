package dev.apex.misc;

public final class AoMath {
    private AoMath() {}

    public interface Src {
        int light(int x, int y, int z);

        float ao(int x, int y, int z);

        boolean translucent(int x, int y, int z);

        boolean opaque(int x, int y, int z);
    }

    public static final int[] DX = {0, 0, 0, 0, -1, 1};
    public static final int[] DY = {-1, 1, 0, 0, 0, 0};
    public static final int[] DZ = {0, 0, -1, 1, 0, 0};

    static final int[][] CORN = {
        {4, 5, 2, 3}, {5, 4, 2, 3}, {1, 0, 5, 4}, {4, 5, 0, 1}, {1, 0, 2, 3}, {0, 1, 2, 3}
    };
    static final int[][][] W = {
        null,
        null,
        {
            {1, 10, 1, 4, 7, 4, 7, 10},
            {1, 11, 1, 5, 7, 5, 7, 11},
            {0, 11, 0, 5, 6, 5, 6, 11},
            {0, 10, 0, 4, 6, 4, 6, 10}
        },
        {
            {1, 10, 7, 10, 7, 4, 1, 4},
            {0, 10, 6, 10, 6, 4, 0, 4},
            {0, 11, 6, 11, 6, 5, 0, 5},
            {1, 11, 7, 11, 7, 5, 1, 5}
        },
        {
            {1, 3, 1, 9, 7, 9, 7, 3},
            {1, 2, 1, 8, 7, 8, 7, 2},
            {0, 2, 0, 8, 6, 8, 6, 2},
            {0, 3, 0, 9, 6, 9, 6, 3}
        },
        {
            {6, 3, 6, 9, 0, 9, 0, 3},
            {6, 2, 6, 8, 0, 8, 0, 2},
            {7, 2, 7, 8, 1, 8, 1, 2},
            {7, 3, 7, 9, 1, 9, 1, 3}
        }
    };
    static final boolean[] NONC = {false, false, true, true, true, true};
    static final int[][] REMAP = {
        {0, 1, 2, 3}, {2, 3, 0, 1}, {3, 0, 1, 2}, {0, 1, 2, 3}, {3, 0, 1, 2}, {1, 2, 3, 0}
    };

    public static void compute(
            Src s,
            int x,
            int y,
            int z,
            int d,
            float[] fs,
            boolean b0,
            boolean b1,
            float[] bright,
            int[] lmap,
            float[] wt) {
        final int dx = DX[d], dy = DY[d], dz = DZ[d];
        final int cx = b0 ? x + dx : x, cy = b0 ? y + dy : y, cz = b0 ? z + dz : z;
        final int[] c = CORN[d];
        final int c0 = c[0], c1 = c[1], c2 = c[2], c3 = c[3];
        final int x3 = cx + DX[c0], y3 = cy + DY[c0], z3 = cz + DZ[c0];
        final int x4 = cx + DX[c1], y4 = cy + DY[c1], z4 = cz + DZ[c1];
        final int x5 = cx + DX[c2], y5 = cy + DY[c2], z5 = cz + DZ[c2];
        final int x6 = cx + DX[c3], y6 = cy + DY[c3], z6 = cz + DZ[c3];
        final int i = s.light(x3, y3, z3),
                j = s.light(x4, y4, z4),
                k = s.light(x5, y5, z5),
                l = s.light(x6, y6, z6);
        final float f = s.ao(x3, y3, z3),
                g = s.ao(x4, y4, z4),
                h = s.ao(x5, y5, z5),
                m = s.ao(x6, y6, z6);
        final boolean bl = s.translucent(x3 + dx, y3 + dy, z3 + dz);
        final boolean bl2 = s.translucent(x4 + dx, y4 + dy, z4 + dz);
        final boolean bl3 = s.translucent(x5 + dx, y5 + dy, z5 + dz);
        final boolean bl4 = s.translucent(x6 + dx, y6 + dy, z6 + dz);
        float n, p, r, t;
        int o, q, ss, u;
        if (!bl3 && !bl) {
            n = f;
            o = i;
        } else {
            final int ax = x3 + DX[c2], ay = y3 + DY[c2], az = z3 + DZ[c2];
            n = s.ao(ax, ay, az);
            o = s.light(ax, ay, az);
        }
        if (!bl4 && !bl) {
            p = f;
            q = i;
        } else {
            final int ax = x3 + DX[c3], ay = y3 + DY[c3], az = z3 + DZ[c3];
            p = s.ao(ax, ay, az);
            q = s.light(ax, ay, az);
        }
        if (!bl3 && !bl2) {
            r = g;
            ss = j;
        } else {
            final int ax = x4 + DX[c2], ay = y4 + DY[c2], az = z4 + DZ[c2];
            r = s.ao(ax, ay, az);
            ss = s.light(ax, ay, az);
        }
        if (!bl4 && !bl2) {
            t = g;
            u = j;
        } else {
            final int ax = x4 + DX[c3], ay = y4 + DY[c3], az = z4 + DZ[c3];
            t = s.ao(ax, ay, az);
            u = s.light(ax, ay, az);
        }
        int v = s.light(x, y, z);
        if (b0 || !s.opaque(x + dx, y + dy, z + dz)) {
            v = s.light(x + dx, y + dy, z + dz);
        }
        final float w = b0 ? s.ao(cx, cy, cz) : s.ao(x, y, z);
        final int[] rm = REMAP[d];
        final float bx = (m + f + p + w) * 0.25F;
        final float by = (h + f + n + w) * 0.25F;
        final float bz = (h + g + r + w) * 0.25F;
        final float ba = (m + g + t + w) * 0.25F;
        if (b1 && NONC[d]) {
            final int[][] vw = W[d];
            for (int a = 0; a < 4; a++) {
                final int[] q8 = vw[a];
                wt[a * 4] = fs[q8[0]] * fs[q8[1]];
                wt[a * 4 + 1] = fs[q8[2]] * fs[q8[3]];
                wt[a * 4 + 2] = fs[q8[4]] * fs[q8[5]];
                wt[a * 4 + 3] = fs[q8[6]] * fs[q8[7]];
            }
            final int ar = blend(l, i, q, v),
                    as = blend(k, i, o, v),
                    at = blend(k, j, ss, v),
                    au = blend(l, j, u, v);
            for (int a = 0; a < 4; a++) {
                final float w0 = wt[a * 4],
                        w1 = wt[a * 4 + 1],
                        w2 = wt[a * 4 + 2],
                        w3 = wt[a * 4 + 3];
                bright[rm[a]] = bx * w0 + by * w1 + bz * w2 + ba * w3;
                lmap[rm[a]] = blend(ar, as, at, au, w0, w1, w2, w3);
            }
        } else {
            lmap[rm[0]] = blend(l, i, q, v);
            lmap[rm[1]] = blend(k, i, o, v);
            lmap[rm[2]] = blend(k, j, ss, v);
            lmap[rm[3]] = blend(l, j, u, v);
            bright[rm[0]] = bx;
            bright[rm[1]] = by;
            bright[rm[2]] = bz;
            bright[rm[3]] = ba;
        }
    }

    static int blend(int i, int j, int k, int l) {
        if (i == 0) {
            i = l;
        }
        if (j == 0) {
            j = l;
        }
        if (k == 0) {
            k = l;
        }
        return i + j + k + l >> 2 & 16711935;
    }

    static int blend(int i, int j, int k, int l, float f, float g, float h, float m) {
        final int n =
                (int)
                                ((i >> 16 & 0xFF) * f
                                        + (j >> 16 & 0xFF) * g
                                        + (k >> 16 & 0xFF) * h
                                        + (l >> 16 & 0xFF) * m)
                        & 0xFF;
        final int o =
                (int) ((i & 0xFF) * f + (j & 0xFF) * g + (k & 0xFF) * h + (l & 0xFF) * m) & 0xFF;
        return n << 16 | o;
    }

    public static void faceShape(boolean fullCube, int[] v, int dir, float[] fs, boolean[] bits) {
        float f = 32.0F, g = 32.0F, h = 32.0F, i = -32.0F, j = -32.0F, k = -32.0F;
        for (int l = 0; l < 4; l++) {
            final float m = Float.intBitsToFloat(v[l * 7]);
            final float n = Float.intBitsToFloat(v[l * 7 + 1]);
            final float o = Float.intBitsToFloat(v[l * 7 + 2]);
            f = Math.min(f, m);
            g = Math.min(g, n);
            h = Math.min(h, o);
            i = Math.max(i, m);
            j = Math.max(j, n);
            k = Math.max(k, o);
        }
        if (fs != null) {
            fs[4] = f;
            fs[5] = i;
            fs[0] = g;
            fs[1] = j;
            fs[2] = h;
            fs[3] = k;
            fs[4 + 6] = 1.0F - f;
            fs[5 + 6] = 1.0F - i;
            fs[0 + 6] = 1.0F - g;
            fs[1 + 6] = 1.0F - j;
            fs[2 + 6] = 1.0F - h;
            fs[3 + 6] = 1.0F - k;
        }
        switch (dir) {
            case 0:
                bits[1] = f >= 1.0E-4F || h >= 1.0E-4F || i <= 0.9999F || k <= 0.9999F;
                bits[0] = (g < 1.0E-4F || fullCube) && g == j;
                break;
            case 1:
                bits[1] = f >= 1.0E-4F || h >= 1.0E-4F || i <= 0.9999F || k <= 0.9999F;
                bits[0] = (j > 0.9999F || fullCube) && g == j;
                break;
            case 2:
                bits[1] = f >= 1.0E-4F || g >= 1.0E-4F || i <= 0.9999F || j <= 0.9999F;
                bits[0] = (h < 1.0E-4F || fullCube) && h == k;
                break;
            case 3:
                bits[1] = f >= 1.0E-4F || g >= 1.0E-4F || i <= 0.9999F || j <= 0.9999F;
                bits[0] = (k > 0.9999F || fullCube) && h == k;
                break;
            case 4:
                bits[1] = g >= 1.0E-4F || h >= 1.0E-4F || j <= 0.9999F || k <= 0.9999F;
                bits[0] = (f < 1.0E-4F || fullCube) && f == i;
                break;
            default:
                bits[1] = g >= 1.0E-4F || h >= 1.0E-4F || j <= 0.9999F || k <= 0.9999F;
                bits[0] = (i > 0.9999F || fullCube) && f == i;
        }
    }

    public static void mulColor(int[] a, int base, int vtx, float f, float g, float h) {
        final int at = base + vtx * 7 + 3;
        int k = a[at];
        final int l = (int) ((k & 0xFF) * f);
        final int m = (int) ((k >> 8 & 0xFF) * g);
        final int n = (int) ((k >> 16 & 0xFF) * h);
        k &= -16777216;
        k |= n << 16 | m << 8 | l;
        a[at] = k;
    }

    public static void shift(int[] a, int base, double d, double e, double f) {
        final float fx = (float) d, fy = (float) e, fz = (float) f;
        for (int k = 0; k < 4; k++) {
            final int l = base + k * 7;
            a[l] = Float.floatToRawIntBits(fx + Float.intBitsToFloat(a[l]));
            a[l + 1] = Float.floatToRawIntBits(fy + Float.intBitsToFloat(a[l + 1]));
            a[l + 2] = Float.floatToRawIntBits(fz + Float.intBitsToFloat(a[l + 2]));
        }
    }
}
