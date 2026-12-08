package dev.apex.cull;

/**
 * The occlusion test of the cull worker: is any of 15 sample points of a box in line of sight of
 * the camera through non-opaque voxels. Not GL.
 */
final class Occlusion {
    private Occlusion() {}

    /** Whether the voxel blocks sight. */
    interface Opaque {
        boolean at(int x, int y, int z);
    }

    private static final double[][] SAMPLES = {
        {0.5, 0.5, 0.5},
        {0.5, 0.92, 0.5},
        {0.5, 0.08, 0.5},
        {0.08, 0.5, 0.5},
        {0.92, 0.5, 0.5},
        {0.5, 0.5, 0.08},
        {0.5, 0.5, 0.92},
        {0.08, 0.08, 0.08},
        {0.92, 0.08, 0.08},
        {0.08, 0.08, 0.92},
        {0.92, 0.08, 0.92},
        {0.08, 0.92, 0.08},
        {0.92, 0.92, 0.08},
        {0.08, 0.92, 0.92},
        {0.92, 0.92, 0.92}
    };

    /**
     * Whether any sample point of the box is in line of sight of the camera. With {@code tol} 0
     * this is the plain test. With {@code tol} > 0 it answers "visible" unless the box is hidden
     * <em>for every camera and box position within {@code tol} of these</em> (camera shift plus box
     * corner shift, per coordinate): an opaque voxel counts as blocking only where the ray passes
     * through its core (the voxel shrunk by {@code tol} on every side), the box's own voxels are
     * exempt up to 1 + 2 * tol around it, and a camera within {@code tol} of an opaque voxel sees
     * everything. Then a hidden result is hidden for the plain test at any such moved position (FIX
     * P1.27).
     */
    static boolean visible(
            Opaque w,
            double cx,
            double cy,
            double cz,
            double x0,
            double y0,
            double z0,
            double x1,
            double y1,
            double z1,
            double tol) {
        final double e = 0.5 + 2.0 * tol;
        if (cx >= x0 - e
                && cx <= x1 + e
                && cy >= y0 - e
                && cy <= y1 + e
                && cz >= z0 - e
                && cz <= z1 + e) {
            return true;
        }
        if (tol > 0.0) {
            for (int x = floor(cx - tol); x <= floor(cx + tol); x++) {
                for (int y = floor(cy - tol); y <= floor(cy + tol); y++) {
                    for (int z = floor(cz - tol); z <= floor(cz + tol); z++) {
                        if (w.at(x, y, z)) {
                            return true;
                        }
                    }
                }
            }
        }
        final double g = tol > 0.0 ? 1.0 + 2.0 * tol : 0.0;
        final int tx0 = floor(x0 - g), ty0 = floor(y0 - g), tz0 = floor(z0 - g);
        final int tx1 = floor(x1 + g), ty1 = floor(y1 + g), tz1 = floor(z1 + g);
        final double sx = x1 - x0, sy = y1 - y0, sz = z1 - z0;
        for (int i = 0; i < SAMPLES.length; i++) {
            final double[] f = SAMPLES[i];
            if (clear(
                    w,
                    cx,
                    cy,
                    cz,
                    x0 + sx * f[0],
                    y0 + sy * f[1],
                    z0 + sz * f[2],
                    tx0,
                    ty0,
                    tz0,
                    tx1,
                    ty1,
                    tz1,
                    tol)) {
                return true;
            }
        }
        return false;
    }

    private static boolean clear(
            Opaque cache,
            double ox,
            double oy,
            double oz,
            double tx,
            double ty,
            double tz,
            int bx0,
            int by0,
            int bz0,
            int bx1,
            int by1,
            int bz1,
            double tol) {
        double dx = tx - ox, dy = ty - oy, dz = tz - oz;
        int x = floor(ox), y = floor(oy), z = floor(oz);
        int stepX = dx > 0 ? 1 : (dx < 0 ? -1 : 0);
        int stepY = dy > 0 ? 1 : (dy < 0 ? -1 : 0);
        int stepZ = dz > 0 ? 1 : (dz < 0 ? -1 : 0);
        final double inf = Double.POSITIVE_INFINITY;
        double tDeltaX = stepX != 0 ? Math.abs(1.0 / dx) : inf;
        double tDeltaY = stepY != 0 ? Math.abs(1.0 / dy) : inf;
        double tDeltaZ = stepZ != 0 ? Math.abs(1.0 / dz) : inf;
        double tMaxX = stepX > 0 ? (x + 1 - ox) / dx : (stepX < 0 ? (ox - x) / -dx : inf);
        double tMaxY = stepY > 0 ? (y + 1 - oy) / dy : (stepY < 0 ? (oy - y) / -dy : inf);
        double tMaxZ = stepZ > 0 ? (z + 1 - oz) / dz : (stepZ < 0 ? (oz - z) / -dz : inf);

        int maxSteps = (int) (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) + 6;
        boolean first = true;
        for (int n = 0; n < maxSteps; n++) {
            if (x >= bx0 && x <= bx1 && y >= by0 && y <= by1 && z >= bz0 && z <= bz1) {
                return true;
            }
            if (!first
                    && cache.at(x, y, z)
                    && (tol == 0.0 || hitsCore(ox, oy, oz, dx, dy, dz, x, y, z, tol))) {
                return false;
            }
            first = false;
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    if (tMaxX > 1.0) {
                        return true;
                    }
                    x += stepX;
                    tMaxX += tDeltaX;
                } else {
                    if (tMaxZ > 1.0) {
                        return true;
                    }
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
            } else if (tMaxY < tMaxZ) {
                if (tMaxY > 1.0) {
                    return true;
                }
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                if (tMaxZ > 1.0) {
                    return true;
                }
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
        return true;
    }

    /**
     * Whether the segment o + t * d, 0 <= t <= 1, passes through the voxel shrunk by {@code tol} on
     * every side.
     */
    private static boolean hitsCore(
            double ox,
            double oy,
            double oz,
            double dx,
            double dy,
            double dz,
            int x,
            int y,
            int z,
            double tol) {
        double t0 = 0.0, t1 = 1.0;
        final double[] o = {ox, oy, oz}, d = {dx, dy, dz};
        final int[] c = {x, y, z};
        for (int a = 0; a < 3; a++) {
            final double lo = c[a] + tol, hi = c[a] + 1 - tol;
            if (d[a] == 0.0) {
                if (o[a] < lo || o[a] > hi) {
                    return false;
                }
            } else {
                double ta = (lo - o[a]) / d[a], tb = (hi - o[a]) / d[a];
                if (ta > tb) {
                    final double tmp = ta;
                    ta = tb;
                    tb = tmp;
                }
                t0 = Math.max(t0, ta);
                t1 = Math.min(t1, tb);
                if (t0 > t1) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
