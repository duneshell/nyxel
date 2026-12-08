package dev.apex.misc;

import org.lwjgl.opengl.GL11;

public final class CloudLists {
    private CloudLists() {}

    private static int fancyBottom, fancyTop, fancySide, fancyKey = -1;
    private static int fastList, fastKey = -1;

    private static int q(float v) {
        final int i = (int) (v * 255.0F + 0.5F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static void v(
            float x,
            float y,
            float z,
            float u,
            float w,
            float r,
            float g,
            float b,
            float nx,
            float ny,
            float nz) {
        GL11.glColor4f(r, g, b, 0.8F);
        GL11.glNormal3f(nx, ny, nz);
        GL11.glTexCoord2f(u, w);
        GL11.glVertex3f(x, y, z);
    }

    public static void fancy(float o, float p, float q) {
        final int key = q(o) | q(p) << 8 | q(q) << 16;
        if (key == fancyKey) {
            return;
        }
        if (fancyKey != -1) {
            GL11.glDeleteLists(fancyBottom, 3);
        }
        fancyKey = key;
        fancyBottom = GL11.glGenLists(3);
        fancyTop = fancyBottom + 1;
        fancySide = fancyBottom + 2;

        final float r = o * 0.9F, s = p * 0.9F, t = q * 0.9F;
        final float u = o * 0.7F, vv = p * 0.7F, w = q * 0.7F;
        final float x = o * 0.8F, y = p * 0.8F, z = q * 0.8F;
        final float k = 0.00390625F;
        final float e = 9.765625E-4F;

        GL11.glNewList(fancyBottom, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int aj = -3; aj <= 4; aj++) {
            for (int ak = -3; ak <= 4; ak++) {
                final float al = aj * 8, am = ak * 8;
                v(
                        al,
                        0.0F,
                        am + 8.0F,
                        (al + 0.0F) * k,
                        (am + 8.0F) * k,
                        u,
                        vv,
                        w,
                        0.0F,
                        -1.0F,
                        0.0F);
                v(
                        al + 8.0F,
                        0.0F,
                        am + 8.0F,
                        (al + 8.0F) * k,
                        (am + 8.0F) * k,
                        u,
                        vv,
                        w,
                        0.0F,
                        -1.0F,
                        0.0F);
                v(
                        al + 8.0F,
                        0.0F,
                        am,
                        (al + 8.0F) * k,
                        (am + 0.0F) * k,
                        u,
                        vv,
                        w,
                        0.0F,
                        -1.0F,
                        0.0F);
                v(al, 0.0F, am, (al + 0.0F) * k, (am + 0.0F) * k, u, vv, w, 0.0F, -1.0F, 0.0F);
            }
        }
        GL11.glEnd();
        GL11.glEndList();

        GL11.glNewList(fancyTop, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int aj = -3; aj <= 4; aj++) {
            for (int ak = -3; ak <= 4; ak++) {
                final float al = aj * 8, am = ak * 8;
                v(
                        al,
                        4.0F - e,
                        am + 8.0F,
                        (al + 0.0F) * k,
                        (am + 8.0F) * k,
                        o,
                        p,
                        q,
                        0.0F,
                        1.0F,
                        0.0F);
                v(
                        al + 8.0F,
                        4.0F - e,
                        am + 8.0F,
                        (al + 8.0F) * k,
                        (am + 8.0F) * k,
                        o,
                        p,
                        q,
                        0.0F,
                        1.0F,
                        0.0F);
                v(
                        al + 8.0F,
                        4.0F - e,
                        am,
                        (al + 8.0F) * k,
                        (am + 0.0F) * k,
                        o,
                        p,
                        q,
                        0.0F,
                        1.0F,
                        0.0F);
                v(al, 4.0F - e, am, (al + 0.0F) * k, (am + 0.0F) * k, o, p, q, 0.0F, 1.0F, 0.0F);
            }
        }
        GL11.glEnd();
        GL11.glEndList();

        GL11.glNewList(fancySide, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int aj = -3; aj <= 4; aj++) {
            for (int ak = -3; ak <= 4; ak++) {
                final float al = aj * 8, am = ak * 8;
                if (aj > -1) {
                    for (int ap = 0; ap < 8; ap++) {
                        final float tu = (al + ap + 0.5F) * k;
                        v(
                                al + ap,
                                0.0F,
                                am + 8.0F,
                                tu,
                                (am + 8.0F) * k,
                                r,
                                s,
                                t,
                                -1.0F,
                                0.0F,
                                0.0F);
                        v(
                                al + ap,
                                4.0F,
                                am + 8.0F,
                                tu,
                                (am + 8.0F) * k,
                                r,
                                s,
                                t,
                                -1.0F,
                                0.0F,
                                0.0F);
                        v(al + ap, 4.0F, am, tu, (am + 0.0F) * k, r, s, t, -1.0F, 0.0F, 0.0F);
                        v(al + ap, 0.0F, am, tu, (am + 0.0F) * k, r, s, t, -1.0F, 0.0F, 0.0F);
                    }
                }
                if (aj <= 1) {
                    for (int ap = 0; ap < 8; ap++) {
                        final float tu = (al + ap + 0.5F) * k;
                        v(
                                al + ap + 1.0F - e,
                                0.0F,
                                am + 8.0F,
                                tu,
                                (am + 8.0F) * k,
                                r,
                                s,
                                t,
                                1.0F,
                                0.0F,
                                0.0F);
                        v(
                                al + ap + 1.0F - e,
                                4.0F,
                                am + 8.0F,
                                tu,
                                (am + 8.0F) * k,
                                r,
                                s,
                                t,
                                1.0F,
                                0.0F,
                                0.0F);
                        v(
                                al + ap + 1.0F - e,
                                4.0F,
                                am,
                                tu,
                                (am + 0.0F) * k,
                                r,
                                s,
                                t,
                                1.0F,
                                0.0F,
                                0.0F);
                        v(
                                al + ap + 1.0F - e,
                                0.0F,
                                am,
                                tu,
                                (am + 0.0F) * k,
                                r,
                                s,
                                t,
                                1.0F,
                                0.0F,
                                0.0F);
                    }
                }
                if (ak > -1) {
                    for (int ap = 0; ap < 8; ap++) {
                        final float tv = (am + ap + 0.5F) * k;
                        v(al, 4.0F, am + ap, (al + 0.0F) * k, tv, x, y, z, 0.0F, 0.0F, -1.0F);
                        v(
                                al + 8.0F,
                                4.0F,
                                am + ap,
                                (al + 8.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                -1.0F);
                        v(
                                al + 8.0F,
                                0.0F,
                                am + ap,
                                (al + 8.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                -1.0F);
                        v(al, 0.0F, am + ap, (al + 0.0F) * k, tv, x, y, z, 0.0F, 0.0F, -1.0F);
                    }
                }
                if (ak <= 1) {
                    for (int ap = 0; ap < 8; ap++) {
                        final float tv = (am + ap + 0.5F) * k;
                        v(
                                al,
                                4.0F,
                                am + ap + 1.0F - e,
                                (al + 0.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                1.0F);
                        v(
                                al + 8.0F,
                                4.0F,
                                am + ap + 1.0F - e,
                                (al + 8.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                1.0F);
                        v(
                                al + 8.0F,
                                0.0F,
                                am + ap + 1.0F - e,
                                (al + 8.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                1.0F);
                        v(
                                al,
                                0.0F,
                                am + ap + 1.0F - e,
                                (al + 0.0F) * k,
                                tv,
                                x,
                                y,
                                z,
                                0.0F,
                                0.0F,
                                1.0F);
                    }
                }
            }
        }
        GL11.glEnd();
        GL11.glEndList();
    }

    public static void callFancy(boolean bottom, boolean top) {
        if (bottom) {
            GL11.glCallList(fancyBottom);
        }
        if (top) {
            GL11.glCallList(fancyTop);
        }
        GL11.glCallList(fancySide);
    }

    public static void fast(float h, float l, float m) {
        final int key = q(h) | q(l) << 8 | q(m) << 16;
        if (key == fastKey) {
            return;
        }
        if (fastKey != -1) {
            GL11.glDeleteLists(fastList, 1);
        }
        fastKey = key;
        fastList = GL11.glGenLists(1);
        final float n = 4.8828125E-4F;
        GL11.glNewList(fastList, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int w = -256; w < 256; w += 32) {
            for (int x = -256; x < 256; x += 32) {
                GL11.glColor4f(h, l, m, 0.8F);
                GL11.glTexCoord2f((w + 0) * n, (x + 32) * n);
                GL11.glVertex3f(w + 0, 0.0F, x + 32);
                GL11.glTexCoord2f((w + 32) * n, (x + 32) * n);
                GL11.glVertex3f(w + 32, 0.0F, x + 32);
                GL11.glTexCoord2f((w + 32) * n, (x + 0) * n);
                GL11.glVertex3f(w + 32, 0.0F, x + 0);
                GL11.glTexCoord2f((w + 0) * n, (x + 0) * n);
                GL11.glVertex3f(w + 0, 0.0F, x + 0);
            }
        }
        GL11.glEnd();
        GL11.glEndList();
    }

    public static void callFast() {
        GL11.glCallList(fastList);
    }
}
