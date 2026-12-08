package dev.apex.misc;

public final class LegionState {
    private LegionState() {}

    public static int unit;
    public static int tex0;
    public static boolean tex0On = true;
    public static boolean tex2On;
    public static float ovR = 1.0F, ovG, ovB, ovA;
    public static boolean lighting, blend, cull;
    public static float r = 1.0F, g = 1.0F, b = 1.0F, a = 1.0F;
    public static float lu, lv;
    public static int depthFunc = 515, blendSrc = 770, blendDst = 771;
    public static int blendSrcA = 770, blendDstA = 771;

    public static void blendFunc(int s, int d) {
        blendFuncSeparate(s, d, s, d);
    }

    public static void blendFuncSeparate(int s, int d, int sa, int da) {
        blendSrc = s;
        blendDst = d;
        blendSrcA = sa;
        blendDstA = da;
    }

    public static boolean alpha;
    public static float alphaRef = -1.0F;

    private static final boolean[][] saved = new boolean[16][6];
    private static int savedN;

    public static void pushAttrib() {
        if (savedN < saved.length) {
            final boolean[] s = saved[savedN];
            s[0] = blend;
            s[1] = alpha;
            s[2] = tex0On;
            s[3] = tex2On;
            s[4] = lighting;
            s[5] = cull;
        }
        savedN++;
    }

    public static void popAttrib() {
        if (savedN <= 0) {
            return;
        }
        savedN--;
        if (savedN < saved.length) {
            final boolean[] s = saved[savedN];
            blend = s[0];
            alpha = s[1];
            tex0On = s[2];
            tex2On = s[3];
            lighting = s[4];
            cull = s[5];
        }
    }

    public static boolean depthMask = true;

    public static final int[] boundU = new int[4];

    public static void bind(int id) {
        if (unit == 0) {
            tex0 = id;
        }
        if ((unit & ~3) == 0) {
            boundU[unit] = id;
        }
    }

    public static void activeTexture(int t) {
        unit = t - 33984;
    }

    public static void texture(boolean on) {
        if (unit == 0) {
            tex0On = on;
        } else if (unit == 2) {
            tex2On = on;
        }
    }

    public static void color(float cr, float cg, float cb, float ca) {
        r = cr;
        g = cg;
        b = cb;
        a = ca;
    }

    public static final int SLOTS = 20;

    public static void snapshot(long[] o) {
        o[0] = unit;
        o[1] = tex0;
        o[2] = tex0On ? 1L : 0L;
        o[3] = tex2On ? 1L : 0L;
        o[4] = lighting ? 1L : 0L;
        o[5] = blend ? 1L : 0L;
        o[6] = cull ? 1L : 0L;
        o[7] = Float.floatToRawIntBits(r);
        o[8] = Float.floatToRawIntBits(g);
        o[9] = Float.floatToRawIntBits(b);
        o[10] = Float.floatToRawIntBits(a);
        o[11] = Float.floatToRawIntBits(lu);
        o[12] = Float.floatToRawIntBits(lv);
        o[13] = depthFunc;
        o[14] = blendSrc;
        o[15] = blendDst;
        o[16] = blendSrcA;
        o[17] = blendDstA;
        o[18] = alpha ? 1L : 0L;
        o[19] = depthMask ? 1L : 0L;
    }

    public static void put(int i, long v) {
        switch (i) {
            case 0:
                unit = (int) v;
                break;
            case 1:
                tex0 = (int) v;
                break;
            case 2:
                tex0On = v != 0L;
                break;
            case 3:
                tex2On = v != 0L;
                break;
            case 4:
                lighting = v != 0L;
                break;
            case 5:
                blend = v != 0L;
                break;
            case 6:
                cull = v != 0L;
                break;
            case 7:
                r = Float.intBitsToFloat((int) v);
                break;
            case 8:
                g = Float.intBitsToFloat((int) v);
                break;
            case 9:
                b = Float.intBitsToFloat((int) v);
                break;
            case 10:
                a = Float.intBitsToFloat((int) v);
                break;
            case 11:
                lu = Float.intBitsToFloat((int) v);
                break;
            case 12:
                lv = Float.intBitsToFloat((int) v);
                break;
            case 13:
                depthFunc = (int) v;
                break;
            case 14:
                blendSrc = (int) v;
                break;
            case 15:
                blendDst = (int) v;
                break;
            case 16:
                blendSrcA = (int) v;
                break;
            case 17:
                blendDstA = (int) v;
                break;
            case 18:
                alpha = v != 0L;
                break;
            case 19:
                depthMask = v != 0L;
                break;
        }
    }

    public static void lightmap(int t, float u, float v) {
        if (t == 33985) {
            lu = u;
            lv = v;
        }
    }
}
