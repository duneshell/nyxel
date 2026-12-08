package dev.apex.misc;

public final class BorderGeometry {
    public float[] data = new float[5 * 4 * 512];
    public int vertices;
    public double anchorX, anchorZ;
    private double kMinX = Double.NaN, kMaxX, kMinZ, kMaxZ, kD;
    private long kRangeX, kRangeZ;
    private int kSides = -1;

    private void put(double x, double y, double z, float u, float v) {
        if ((vertices + 1) * 5 > data.length) {
            data = java.util.Arrays.copyOf(data, data.length * 2);
        }
        int o = vertices * 5;
        data[o] = (float) (x - anchorX);
        data[o + 1] = (float) y;
        data[o + 2] = (float) (z - anchorZ);
        data[o + 3] = u;
        data[o + 4] = v;
        vertices++;
    }

    public void update(
            double g, double i, double d, double minX, double maxX, double minZ, double maxZ) {
        double rz = Math.max(Math.floor(i - d), minZ);
        double sz = Math.min(Math.ceil(i + d), maxZ);
        double rx = Math.max(Math.floor(g - d), minX);
        double sx = Math.min(Math.ceil(g + d), maxX);
        int sides =
                (g > maxX - d ? 1 : 0)
                        | (g < minX + d ? 2 : 0)
                        | (i > maxZ - d ? 4 : 0)
                        | (i < minZ + d ? 8 : 0);
        if (sides == kSides
                && minX == kMinX
                && maxX == kMaxX
                && minZ == kMinZ
                && maxZ == kMaxZ
                && d == kD
                && Double.doubleToLongBits(rz) + Double.doubleToLongBits(sz) == kRangeZ
                && Double.doubleToLongBits(rx) + Double.doubleToLongBits(sx) == kRangeX) {
            return;
        }
        kSides = sides;
        kMinX = minX;
        kMaxX = maxX;
        kMinZ = minZ;
        kMaxZ = maxZ;
        kD = d;
        kRangeZ = Double.doubleToLongBits(rz) + Double.doubleToLongBits(sz);
        kRangeX = Double.doubleToLongBits(rx) + Double.doubleToLongBits(sx);
        vertices = 0;
        anchorX = Math.floor(g - d);
        anchorZ = Math.floor(i - d);
        if ((sides & 1) != 0) {
            wallX(maxX, rz, sz);
        }
        if ((sides & 2) != 0) {
            wallX(minX, rz, sz);
        }
        if ((sides & 4) != 0) {
            wallZ(maxZ, rx, sx);
        }
        if ((sides & 8) != 0) {
            wallZ(minZ, rx, sx);
        }
    }

    private void wallX(double x, double r, double s) {
        float t = 0.0F;
        for (double u = r; u < s; t += 0.5F) {
            double v = Math.min(1.0, s - u);
            float w = (float) v * 0.5F;
            put(x, 256.0, u, t, 0.0F);
            put(x, 256.0, u + v, w + t, 0.0F);
            put(x, 0.0, u + v, w + t, 128.0F);
            put(x, 0.0, u, t, 128.0F);
            u++;
        }
    }

    private void wallZ(double z, double r, double s) {
        float t = 0.0F;
        for (double u = r; u < s; t += 0.5F) {
            double v = Math.min(1.0, s - u);
            float w = (float) v * 0.5F;
            put(u, 256.0, z, t, 0.0F);
            put(u + v, 256.0, z, w + t, 0.0F);
            put(u + v, 0.0, z, w + t, 128.0F);
            put(u, 0.0, z, t, 128.0F);
            u++;
        }
    }
}
