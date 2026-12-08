package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tessellator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;

public final class ExplosionBatch {
    private ExplosionBatch() {}

    private static float[] q = new float[23 * 256];
    private static int n;
    private static VertexFormat format;
    private static Identifier location;
    private static TextureManager textures;

    public static void add(
            VertexFormat fmt,
            Identifier loc,
            TextureManager tm,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            float x2,
            float y2,
            float z2,
            float x3,
            float y3,
            float z3,
            float u0,
            float u1,
            float v0,
            float v1,
            float r,
            float g,
            float b) {
        format = fmt;
        location = loc;
        textures = tm;
        if (n + 23 > q.length) {
            q = java.util.Arrays.copyOf(q, q.length * 2);
        }
        final float[] a = q;
        int i = n;
        a[i++] = x0;
        a[i++] = y0;
        a[i++] = z0;
        a[i++] = x1;
        a[i++] = y1;
        a[i++] = z1;
        a[i++] = x2;
        a[i++] = y2;
        a[i++] = z2;
        a[i++] = x3;
        a[i++] = y3;
        a[i++] = z3;
        a[i++] = u0;
        a[i++] = u1;
        a[i++] = v0;
        a[i++] = v1;
        a[i++] = r;
        a[i++] = g;
        a[i++] = b;
        n = i;
    }

    public static void flush() {
        if (n == 0) {
            return;
        }
        final int end = n;
        n = 0;
        textures.bind(location);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableLighting();
        Lighting.turnOff();
        final Tessellator t = Tessellator.getInstance();
        final BufferBuilder bb = t.getBuilder();
        bb.begin(7, format);
        final float[] a = q;
        for (int i = 0; i + 19 <= end; i += 19) {
            final float u0 = a[i + 12], u1 = a[i + 13], v0 = a[i + 14], v1 = a[i + 15];
            final float r = a[i + 16], g = a[i + 17], b = a[i + 18];
            vert(bb, a[i], a[i + 1], a[i + 2], u1, v1, r, g, b);
            vert(bb, a[i + 3], a[i + 4], a[i + 5], u1, v0, r, g, b);
            vert(bb, a[i + 6], a[i + 7], a[i + 8], u0, v0, r, g, b);
            vert(bb, a[i + 9], a[i + 10], a[i + 11], u0, v1, r, g, b);
        }
        t.end();
        GlStateManager.enableLighting();
    }

    private static void vert(
            BufferBuilder bb,
            float x,
            float y,
            float z,
            float u,
            float v,
            float r,
            float g,
            float b) {
        bb.vertex(x, y, z)
                .texture(u, v)
                .color(r, g, b, 1.0F)
                .texture2(0, 240)
                .normal(0.0F, 1.0F, 0.0F)
                .nextVertex();
    }
}
