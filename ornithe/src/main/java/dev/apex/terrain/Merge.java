package dev.apex.terrain;

import java.util.HashMap;

final class Merge {
    private Merge() {}

    private static final int UNIT = 2048, ORIGIN = 4 * 2048, MAX = 15;

    static int merge(int[] words, int used, int facing, int[] out) {
        return merge(words, used, facing, out, false);
    }

    static int alphaCode(int a) {
        return a == 255 ? 255 : 239 + (a >> 4);
    }

    private static void plain(int[] out, int w, boolean tr) {
        for (int v = 0; v < 4; v++) {
            final int c = out[w + v * 4 + 2];
            out[w + v * 4 + 2] = tr ? (c & 0x00FFFFFF) | alphaCode(c >>> 24) << 24 : c | 0xFF000000;
        }
    }

    static int merge(int[] words, int used, int facing, int[] out, boolean tr) {
        final int n = used / Mesh.WORDS;
        final int nAxis = facing % 3, aAxis = (nAxis + 1) % 3, bAxis = (nAxis + 2) % 3;
        final boolean[] cand = new boolean[n];
        final int[] ca = new int[n], cb = new int[n], plane = new int[n], orient = new int[n];
        final long[] kA = new long[n], kB = new long[n];
        final int[] lo = new int[2 * n];
        final HashMap<Long, Integer> cell = new HashMap<>(n * 2);
        final int[] pos = new int[12];
        for (int i = 0; i < n; i++) {
            final int o = i * Mesh.WORDS;
            if (!unit(words, o, nAxis, aAxis, bAxis, pos)) {
                continue;
            }
            cand[i] = true;
            int aLo = Integer.MAX_VALUE, bLo = Integer.MAX_VALUE;
            for (int v = 0; v < 4; v++) {
                aLo = Math.min(aLo, pos[v * 3 + aAxis]);
                bLo = Math.min(bLo, pos[v * 3 + bAxis]);
            }
            lo[2 * i] = aLo;
            lo[2 * i + 1] = bLo;
            ca[i] = (aLo - ORIGIN + 64 * UNIT) / UNIT;
            cb[i] = (bLo - ORIGIN + 64 * UNIT) / UNIT;
            plane[i] = pos[nAxis];
            final int col = words[o + 2], light = words[o + 1] >>> 16;
            kA[i] = (long) plane[i] | (long) (col & 0xFFFFFF) << 16 | (long) light << 40;
            int umin = 65535, umax = 0, vmin = 65535, vmax = 0;
            for (int v = 0; v < 4; v++) {
                final int uv = words[o + v * 4 + 3];
                umin = Math.min(umin, uv & 0xFFFF);
                umax = Math.max(umax, uv & 0xFFFF);
                vmin = Math.min(vmin, uv >>> 16);
                vmax = Math.max(vmax, uv >>> 16);
            }
            kB[i] = (long) umin | (long) umax << 16 | (long) vmin << 32 | (long) vmax << 48;
            orient[i] = orientation(words, o, pos, aAxis, bAxis, aLo, bLo, umin, vmin);
            if (orient[i] < 0) {
                cand[i] = false;
                continue;
            }
            cell.putIfAbsent(key(plane[i], ca[i], cb[i]), i);
        }
        final boolean[] done = new boolean[n];
        int w = 0;
        for (int i = 0; i < n; i++) {
            final int o = i * Mesh.WORDS;
            if (done[i]) {
                continue;
            }
            done[i] = true;
            if (!cand[i]) {
                System.arraycopy(words, o, out, w, Mesh.WORDS);
                plain(out, w, tr);
                w += Mesh.WORDS;
                continue;
            }
            int na = 1;
            while (na < MAX
                    && take(cell, done, cand, plane[i], ca[i] + na, cb[i], i, kA, kB, orient, false)
                            >= 0) {
                na++;
            }
            int nb = 1;
            grow:
            while (nb < MAX) {
                for (int k = 0; k < na; k++) {
                    if (take(
                                    cell,
                                    done,
                                    cand,
                                    plane[i],
                                    ca[i] + k,
                                    cb[i] + nb,
                                    i,
                                    kA,
                                    kB,
                                    orient,
                                    false)
                            < 0) {
                        break grow;
                    }
                }
                nb++;
            }
            for (int y = 0; y < nb; y++) {
                for (int x = 0; x < na; x++) {
                    if (x != 0 || y != 0) {
                        done[
                                        take(
                                                cell, done, cand, plane[i], ca[i] + x, cb[i] + y, i,
                                                kA, kB, orient, true)] =
                                true;
                    }
                }
            }
            System.arraycopy(words, o, out, w, Mesh.WORDS);
            if (na * nb > 1) {
                final boolean uOnA = (orient[i] & 1) != 0;
                final int ru = uOnA ? na : nb, rv = uOnA ? nb : na;
                final int aLo = lo[2 * i], bLo = lo[2 * i + 1];
                for (int v = 0; v < 4; v++) {
                    final int q = w + v * 4;
                    final int x = out[q] & 0xFFFF, y = out[q] >>> 16, z = out[q + 1] & 0xFFFF;
                    final int[] p = {x, y, z};
                    if (p[aAxis] > aLo) p[aAxis] = aLo + na * UNIT;
                    if (p[bAxis] > bLo) p[bAxis] = bLo + nb * UNIT;
                    out[q] = p[0] | p[1] << 16;
                    out[q + 1] = p[2] | (out[q + 1] & 0xFFFF0000);
                    out[q + 2] = (out[q + 2] & 0x00FFFFFF) | ((ru - 1) << 4 | (rv - 1)) << 24;
                }
            } else {
                plain(out, w, tr);
            }
            w += Mesh.WORDS;
        }
        return w;
    }

    private static long key(int plane, int a, int b) {
        return (long) plane << 24 | (long) (a & 0xFFF) << 12 | (b & 0xFFF);
    }

    private static int take(
            HashMap<Long, Integer> cell,
            boolean[] done,
            boolean[] cand,
            int plane,
            int a,
            int b,
            int seed,
            long[] kA,
            long[] kB,
            int[] orient,
            boolean get) {
        final Integer j = cell.get(key(plane, a, b));
        if (j == null) {
            return -1;
        }
        final int k = j;
        if (!cand[k]
                || k == seed
                || (!get && done[k])
                || kA[k] != kA[seed]
                || kB[k] != kB[seed]
                || orient[k] != orient[seed]) {
            return -1;
        }
        return k;
    }

    static int info(int[] w, int nAxis, int aAxis, int bAxis) {
        final int[] pos = new int[12];
        if (!unit(w, 0, nAxis, aAxis, bAxis, pos)) {
            return -1;
        }
        int aLo = Integer.MAX_VALUE, bLo = Integer.MAX_VALUE, umin = 65535, vmin = 65535;
        for (int v = 0; v < 4; v++) {
            aLo = Math.min(aLo, pos[v * 3 + aAxis]);
            bLo = Math.min(bLo, pos[v * 3 + bAxis]);
            umin = Math.min(umin, w[v * 4 + 3] & 0xFFFF);
            vmin = Math.min(vmin, w[v * 4 + 3] >>> 16);
        }
        return orientation(w, 0, pos, aAxis, bAxis, aLo, bLo, umin, vmin);
    }

    private static boolean unit(int[] w, int o, int nAxis, int aAxis, int bAxis, int[] pos) {
        final int col = w[o + 2], light = w[o + 1] >>> 16;
        if (col >>> 24 != 0xFF) {
            return false;
        }
        for (int v = 0; v < 4; v++) {
            final int q = o + v * 4;
            if (w[q + 2] != col || w[q + 1] >>> 16 != light) {
                return false;
            }
            pos[v * 3] = w[q] & 0xFFFF;
            pos[v * 3 + 1] = w[q] >>> 16;
            pos[v * 3 + 2] = w[q + 1] & 0xFFFF;
        }
        int pn = pos[nAxis];
        for (int v = 1; v < 4; v++) {
            if (pos[v * 3 + nAxis] != pn) {
                return false;
            }
        }
        for (final int axis : new int[] {aAxis, bAxis}) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int v = 0; v < 4; v++) {
                lo = Math.min(lo, pos[v * 3 + axis]);
                hi = Math.max(hi, pos[v * 3 + axis]);
            }
            if (hi - lo != UNIT || (lo - ORIGIN) % UNIT != 0) {
                return false;
            }
            for (int v = 0; v < 4; v++) {
                final int p = pos[v * 3 + axis];
                if (p != lo && p != hi) {
                    return false;
                }
            }
        }
        int aLo =
                Math.min(
                        Math.min(pos[aAxis], pos[3 + aAxis]),
                        Math.min(pos[6 + aAxis], pos[9 + aAxis]));
        int bLo =
                Math.min(
                        Math.min(pos[bAxis], pos[3 + bAxis]),
                        Math.min(pos[6 + bAxis], pos[9 + bAxis]));
        int seen = 0;
        for (int v = 0; v < 4; v++) {
            seen |= 1 << ((pos[v * 3 + aAxis] > aLo ? 1 : 0) | (pos[v * 3 + bAxis] > bLo ? 2 : 0));
        }
        if (seen != 15) {
            return false;
        }
        final int c0 = (pos[aAxis] > aLo ? 1 : 0) | (pos[bAxis] > bLo ? 2 : 0),
                c2 = (pos[6 + aAxis] > aLo ? 1 : 0) | (pos[6 + bAxis] > bLo ? 2 : 0);
        return (c0 ^ c2) == 3;
    }

    private static int orientation(
            int[] w, int o, int[] pos, int aAxis, int bAxis, int aLo, int bLo, int umin, int vmin) {
        boolean uA = true, uB = true, vA = true, vB = true;
        for (int v = 0; v < 4; v++) {
            final int ia = pos[v * 3 + aAxis] > aLo ? 1 : 0, ib = pos[v * 3 + bAxis] > bLo ? 1 : 0;
            final int uh = (w[o + v * 4 + 3] & 0xFFFF) > umin ? 1 : 0,
                    vh = (w[o + v * 4 + 3] >>> 16) > vmin ? 1 : 0;
            if (uh != ia) uA = false;
            if (uh != ib) uB = false;
            if (vh != ia) vA = false;
            if (vh != ib) vB = false;
        }
        boolean uAr = true, uBr = true, vAr = true, vBr = true;
        for (int v = 0; v < 4; v++) {
            final int ia = pos[v * 3 + aAxis] > aLo ? 1 : 0, ib = pos[v * 3 + bAxis] > bLo ? 1 : 0;
            final int uh = (w[o + v * 4 + 3] & 0xFFFF) > umin ? 1 : 0,
                    vh = (w[o + v * 4 + 3] >>> 16) > vmin ? 1 : 0;
            if (uh != 1 - ia) uAr = false;
            if (uh != 1 - ib) uBr = false;
            if (vh != 1 - ia) vAr = false;
            if (vh != 1 - ib) vBr = false;
        }
        final boolean uOnA = uA || uAr, uOnB = uB || uBr, vOnA = vA || vAr, vOnB = vB || vBr;
        if (uOnA && vOnB && !uOnB && !vOnA) {
            return 1 | (uAr ? 2 : 0) | (vBr ? 4 : 0);
        }
        if (uOnB && vOnA && !uOnA && !vOnB) {
            return (uBr ? 2 : 0) | (vAr ? 4 : 0);
        }
        return -1;
    }
}
