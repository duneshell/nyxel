package dev.apex.mc;

public final class Planes {
    public interface Holder {
        Planes apex$planes();
    }

    private final float[] p = new float[24];
    private boolean valid;

    public void set(float[] proj, float[] mv) {
        final float[] c = new float[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                float v = 0;
                for (int k = 0; k < 4; k++) {
                    v += proj[k * 4 + row] * mv[col * 4 + k];
                }
                c[col * 4 + row] = v;
            }
        }
        for (int i = 0; i < 6; i++) {
            final int axis = i >> 1;
            final float sign = (i & 1) == 0 ? 1f : -1f;
            for (int k = 0; k < 4; k++) {
                this.p[i * 4 + k] = c[k * 4 + 3] + sign * c[k * 4 + axis];
            }
        }
        this.valid = true;
    }

    public boolean test(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!this.valid) {
            return true;
        }
        final float[] p = this.p;
        for (int i = 0; i < 24; i += 4) {
            final float a = p[i], b = p[i + 1], c = p[i + 2];
            if (a * (a >= 0 ? x1 : x0) + b * (b >= 0 ? y1 : y0) + c * (c >= 0 ? z1 : z0) + p[i + 3]
                    < 0) {
                return false;
            }
        }
        return true;
    }
}
