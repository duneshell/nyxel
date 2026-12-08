package dev.apex.terrain;

public final class Visibility {
    private Visibility() {}

    public static final int ALL = 0x7FFF;
    private static final int[][] PAIR = new int[6][6];
    static final int[] DX = {-1, 1, 0, 0, 0, 0}, DY = {0, 0, -1, 1, 0, 0}, DZ = {0, 0, 0, 0, -1, 1};

    static {
        int bit = 0;
        for (int a = 0; a < 6; a++) {
            for (int b = a + 1; b < 6; b++) {
                PAIR[a][b] = PAIR[b][a] = 1 << bit++;
            }
        }
    }

    static boolean passes(int conn, int in, int out) {
        return in != out && (conn & PAIR[in][out]) != 0;
    }

    private static final ThreadLocal<int[]> STACK = ThreadLocal.withInitial(() -> new int[4096]);

    public static int connectivity(boolean[] open) {
        int openCells = 0;
        for (int i = 0; i < 4096; i++) {
            if (open[i]) {
                openCells++;
            }
        }
        if (openCells == 4096) {
            return ALL;
        }
        if (openCells == 0) {
            return 0;
        }
        final int[] stack = STACK.get();
        int conn = 0;
        for (int start = 0; start < 4096; start++) {
            if (!open[start]) {
                continue;
            }
            int sp = 0, faces = 0;
            stack[sp++] = start;
            open[start] = false;
            while (sp > 0) {
                final int c = stack[--sp];
                final int x = c & 15, z = c >> 4 & 15, y = c >> 8;
                if (x == 0) faces |= 1;
                if (x == 15) faces |= 2;
                if (y == 0) faces |= 4;
                if (y == 15) faces |= 8;
                if (z == 0) faces |= 16;
                if (z == 15) faces |= 32;
                if (x > 0 && open[c - 1]) {
                    open[c - 1] = false;
                    stack[sp++] = c - 1;
                }
                if (x < 15 && open[c + 1]) {
                    open[c + 1] = false;
                    stack[sp++] = c + 1;
                }
                if (z > 0 && open[c - 16]) {
                    open[c - 16] = false;
                    stack[sp++] = c - 16;
                }
                if (z < 15 && open[c + 16]) {
                    open[c + 16] = false;
                    stack[sp++] = c + 16;
                }
                if (y > 0 && open[c - 256]) {
                    open[c - 256] = false;
                    stack[sp++] = c - 256;
                }
                if (y < 15 && open[c + 256]) {
                    open[c + 256] = false;
                    stack[sp++] = c + 256;
                }
            }
            for (int a = 0; a < 6; a++) {
                if ((faces >> a & 1) == 0) {
                    continue;
                }
                for (int b = a + 1; b < 6; b++) {
                    if ((faces >> b & 1) != 0) {
                        conn |= PAIR[a][b];
                    }
                }
            }
            if (conn == ALL) {
                return ALL;
            }
        }
        return conn;
    }

    public static int index(int side, int sy, int cx, int cy, int cz) {
        return (Math.floorMod(cx, side) * side + Math.floorMod(cz, side)) * sy + cy;
    }

    private static int pack(int dx, int cy, int dz, int inc) {
        return (dx + 128) << 24 | (dz + 128) << 16 | cy << 8 | inc;
    }

    public static int flood(
            int side,
            int sy,
            int range,
            int ccx,
            int ccy,
            int ccz,
            int[] conn,
            byte[] in,
            int[] q) {
        java.util.Arrays.fill(in, (byte) 0);
        int head = 0, tail = 0, reached = 1;
        in[index(side, sy, ccx, ccy, ccz)] = (byte) 0x40;
        q[tail++] = pack(0, ccy, 0, 6);
        while (head < tail) {
            final int e = q[head++];
            final int dx = (e >>> 24) - 128,
                    dz = (e >> 16 & 255) - 128,
                    cy = e >> 8 & 255,
                    inc = e & 255;
            final int c = conn[index(side, sy, ccx + dx, cy, ccz + dz)];
            for (int f = 0; f < 6; f++) {
                if (inc != 6 && !passes(c, inc, f)) {
                    continue;
                }
                final int away = f < 2 ? dx : f < 4 ? cy - ccy : dz;
                if ((f & 1) == 0 ? away > 1 : away < -1) {
                    continue;
                }
                final int ndx = dx + DX[f], ndy = cy + DY[f], ndz = dz + DZ[f];
                if (ndy < 0
                        || ndy >= sy
                        || ndx < -range
                        || ndx > range
                        || ndz < -range
                        || ndz > range) {
                    continue;
                }
                final int ni = index(side, sy, ccx + ndx, ndy, ccz + ndz), face = f ^ 1;
                if ((in[ni] >> face & 1) != 0) {
                    continue;
                }
                if (in[ni] == 0) {
                    reached++;
                }
                in[ni] |= (byte) (1 << face);
                q[tail++] = pack(ndx, ndy, ndz, face);
            }
        }
        return reached;
    }
}
