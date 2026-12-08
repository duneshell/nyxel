package dev.apex.font;

import net.minecraft.resource.Identifier;

public final class GlyphSink {
    public float[] data = new float[12 * 64];
    public Identifier[] tex = new Identifier[64];
    public int n;
    public float[] rects = new float[8 * 16];
    public int rn;
    public boolean obf;

    public void glyph(
            Identifier t,
            float x,
            float y,
            float skew,
            float w,
            float u0,
            float v0,
            float u1,
            float v1,
            float r,
            float g,
            float b,
            float a) {
        if (n * 12 + 12 > data.length) {
            data = java.util.Arrays.copyOf(data, data.length * 2);
            tex = java.util.Arrays.copyOf(tex, tex.length * 2);
        }
        final int o = n * 12;
        data[o] = x;
        data[o + 1] = y;
        data[o + 2] = skew;
        data[o + 3] = w;
        data[o + 4] = u0;
        data[o + 5] = v0;
        data[o + 6] = u1;
        data[o + 7] = v1;
        data[o + 8] = r;
        data[o + 9] = g;
        data[o + 10] = b;
        data[o + 11] = a;
        tex[n++] = t;
    }

    public void rect(float x0, float yb, float x1, float yt, float r, float g, float b, float a) {
        if (rn + 8 > rects.length) {
            rects = java.util.Arrays.copyOf(rects, rects.length * 2);
        }
        rects[rn] = x0;
        rects[rn + 1] = yb;
        rects[rn + 2] = x1;
        rects[rn + 3] = yt;
        rects[rn + 4] = r;
        rects[rn + 5] = g;
        rects[rn + 6] = b;
        rects[rn + 7] = a;
        rn += 8;
    }
}
