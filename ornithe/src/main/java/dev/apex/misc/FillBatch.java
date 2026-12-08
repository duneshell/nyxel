package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;

public final class FillBatch {
    private int[] q = new int[5 * 32];
    private int n;

    public void add(int x1, int y1, int x2, int y2, int argb) {
        if ((n + 1) * 5 > q.length) {
            q = java.util.Arrays.copyOf(q, q.length * 2);
        }
        int o = n * 5;
        q[o] = x1;
        q[o + 1] = y1;
        q[o + 2] = x2;
        q[o + 3] = y2;
        q[o + 4] = argb;
        n++;
    }

    public int[] snapshot() {
        return java.util.Arrays.copyOf(q, n * 5);
    }

    public void addAll(int[] rects) {
        if (rects.length > q.length) {
            q = java.util.Arrays.copyOf(q, Math.max(rects.length, q.length * 2));
        }
        System.arraycopy(rects, 0, q, 0, rects.length);
        n = rects.length / 5;
    }

    public void flush() {
        if (n == 0) {
            return;
        }
        if (GuiEngine.active()) {
            int done = 0;
            while (done < n
                    && GuiEngine.fill(
                            q[done * 5],
                            q[done * 5 + 1],
                            q[done * 5 + 2],
                            q[done * 5 + 3],
                            q[done * 5 + 4])) {
                done++;
            }
            if (done == n) {
                n = 0;
                return;
            }
            System.arraycopy(q, done * 5, q, 0, (n - done) * 5);
            n -= done;
        }
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuilder();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        b.begin(7, DefaultVertexFormat.POSITION_COLOR);
        int last = 0;
        for (int i = 0; i < n; i++) {
            int o = i * 5;
            int x1 = q[o], y1 = q[o + 1], x2 = q[o + 2], y2 = q[o + 3];
            int m = q[o + 4];
            last = m;
            if (x1 < x2) {
                int s = x1;
                x1 = x2;
                x2 = s;
            }
            if (y1 < y2) {
                int s = y1;
                y1 = y2;
                y2 = s;
            }
            int r = m >> 16 & 0xFF, g = m >> 8 & 0xFF, bl = m & 0xFF, a = m >> 24 & 0xFF;
            b.vertex(x1, y2, 0.0).color(r, g, bl, a).nextVertex();
            b.vertex(x2, y2, 0.0).color(r, g, bl, a).nextVertex();
            b.vertex(x2, y1, 0.0).color(r, g, bl, a).nextVertex();
            b.vertex(x1, y1, 0.0).color(r, g, bl, a).nextVertex();
        }
        t.end();
        n = 0;
        GlStateManager.color4f(
                (last >> 16 & 0xFF) / 255.0F,
                (last >> 8 & 0xFF) / 255.0F,
                (last & 0xFF) / 255.0F,
                (last >> 24 & 0xFF) / 255.0F);
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
    }
}
