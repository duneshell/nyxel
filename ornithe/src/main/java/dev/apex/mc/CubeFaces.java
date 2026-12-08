package dev.apex.mc;

import dev.apex.misc.BlockMesh;

final class CubeFaces {
    private CubeFaces() {}

    private static final int[] DX = {0, 0, 0, 0, -1, 1},
            DY = {-1, 1, 0, 0, 0, 0},
            DZ = {0, 0, -1, 1, 0, 0};
    private static final int[][] RUN = {{1, 0, 0}, {1, 0, 0}, {0, 0, 1}},
            OTHER = {{0, 0, 1}, {0, 1, 0}, {0, 1, 0}};

    static int count(
            int[] cells,
            byte[] per,
            byte[] mergeable,
            boolean ao,
            boolean merge,
            int[] facing,
            int[] perFacing,
            boolean[] m,
            int[] saved) {
        int total = 0;
        for (int d = 0; d < 6; d++) {
            final int[] a = RUN[d >> 1], b = OTHER[d >> 1];
            final int dx = DX[d], dy = DY[d], dz = DZ[d];
            int n = 0;
            if (merge) {
                java.util.Arrays.fill(m, false);
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        final int ci = BlockMesh.cellIndex(x, y, z) * 4;
                        final int cls = cells[ci + 1] & 0xFFFF;
                        if (cls == 0) {
                            continue;
                        }
                        final int ni = BlockMesh.cellIndex(x + dx, y + dy, z + dz) * 4;
                        if ((cells[ni + 1] & 0x10000) != 0) {
                            continue;
                        }
                        final int k = per[cls * 6 + d];
                        if (k == 0) {
                            continue;
                        }
                        if (!merge
                                || k != 1
                                || mergeable[cls * 6 + d] == 0
                                || !flat(cells, ni, x + dx, y + dy, z + dz, a, b, ao)) {
                            n += k;
                            continue;
                        }
                        m[y << 8 | z << 4 | x] = true;
                        saved[0]++;
                    }
                }
            }
            if (merge) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            final int at = y << 8 | z << 4 | x;
                            if (!m[at]) {
                                continue;
                            }
                            final int px = x - a[0], py = y - a[1], pz = z - a[2];
                            if (px >= 0
                                    && pz >= 0
                                    && m[py << 8 | pz << 4 | px]
                                    && same(cells, x, y, z, px, py, pz, dx, dy, dz, ao)) {
                                continue;
                            }
                            n++;
                            saved[0]--;
                        }
                    }
                }
            }
            perFacing[facing[d]] += n;
            total += n;
        }
        return total;
    }

    private static boolean flat(
            int[] cells, int ni, int nx, int ny, int nz, int[] a, int[] b, boolean ao) {
        if (!ao) {
            return true;
        }
        final int light = cells[ni], bits = cells[ni + 2];
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                final int qi =
                        BlockMesh.cellIndex(
                                        nx + a[0] * i + b[0] * j,
                                        ny + a[1] * i + b[1] * j,
                                        nz + a[2] * i + b[2] * j)
                                * 4;
                if (cells[qi] != light || cells[qi + 2] != bits || (cells[qi + 1] & 0x20000) != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean same(
            int[] cells,
            int x,
            int y,
            int z,
            int px,
            int py,
            int pz,
            int dx,
            int dy,
            int dz,
            boolean ao) {
        final int ci = BlockMesh.cellIndex(x, y, z) * 4, pi = BlockMesh.cellIndex(px, py, pz) * 4;
        if ((cells[ci + 1] & 0xFFFF) != (cells[pi + 1] & 0xFFFF)
                || cells[ci + 3] != cells[pi + 3]) {
            return false;
        }
        final int ni = BlockMesh.cellIndex(x + dx, y + dy, z + dz) * 4,
                qi = BlockMesh.cellIndex(px + dx, py + dy, pz + dz) * 4;
        return cells[ni] == cells[qi] && (!ao || cells[ni + 2] == cells[qi + 2]);
    }
}
