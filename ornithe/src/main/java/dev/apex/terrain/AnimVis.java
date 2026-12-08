package dev.apex.terrain;

import com.mojang.blaze3d.platform.TextureUtil;
import dev.apex.misc.AnimGpu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.render.texture.TextureAtlasSprite;

public final class AnimVis {
    private AnimVis() {}

    public static final int WATER = 1, LAVA = 2;

    private static volatile int[] rect;

    private static boolean waterVis = true, lavaVis = true;
    private static int waterHold, lavaHold;
    private static boolean pendingReplay;

    public static final class Hold {
        public boolean stale;
        List<int[][]> frames;
        AnimGpu.Entry gpu;
        int[][] data;
        int w, h, x, y;
        boolean blur, clamp;
        final int kind;

        public Hold(int kind) {
            this.kind = kind;
        }
    }

    private static final ArrayList<Hold> HOLDS = new ArrayList<>();

    public static Hold hold(int kind) {
        final Hold h = new Hold(kind);
        HOLDS.add(h);
        return h;
    }

    public static void drop(Hold h) {
        h.stale = false;
        h.data = null;
        h.frames = null;
        h.gpu = null;
        HOLDS.remove(h);
    }

    public static void sprites(
            TextureAtlasSprite water0,
            TextureAtlasSprite water1,
            TextureAtlasSprite lava0,
            TextureAtlasSprite lava1) {
        if (water0 == null || water1 == null || lava0 == null || lava1 == null) {
            rect = null;
            return;
        }
        final TextureAtlasSprite[] s = {water0, water1, lava0, lava1};
        final int[] r = new int[16];
        for (int i = 0; i < 4; i++) {
            r[i * 4] = Math.round(s[i].getUMin() * 65535.0F) - 2;
            r[i * 4 + 1] = Math.round(s[i].getUMax() * 65535.0F) + 2;
            r[i * 4 + 2] = Math.round(s[i].getVMin() * 65535.0F) - 2;
            r[i * 4 + 3] = Math.round(s[i].getVMax() * 65535.0F) + 2;
        }
        rect = r;
    }

    public static int mask(int u, int v) {
        final int[] r = rect;
        if (r == null) {
            return 0;
        }
        for (int i = 0; i < 4; i++) {
            final int o = i * 4;
            if (u >= r[o] && u <= r[o + 1] && v >= r[o + 2] && v <= r[o + 3]) {
                return i < 2 ? WATER : LAVA;
            }
        }
        return 0;
    }

    public static boolean touchesLiquid(float u, float v) {
        return mask(Math.round(u * 65535.0F), Math.round(v * 65535.0F)) != 0;
    }

    public static boolean visible(int kind) {
        if (rect == null) {
            return true;
        }
        return kind == WATER ? waterVis : lavaVis;
    }

    public static void frame(boolean water, boolean lava, boolean atlasBound) {
        waterHold = water ? 12 : Math.max(0, waterHold - 1);
        lavaHold = lava ? 12 : Math.max(0, lavaHold - 1);
        final boolean w = waterHold > 0, l = lavaHold > 0;
        if (w && !waterVis || l && !lavaVis) {
            pendingReplay = true;
        }
        waterVis = w;
        lavaVis = l;
        if (pendingReplay && atlasBound) {
            pendingReplay = false;
            for (int i = 0, n = HOLDS.size(); i < n; i++) {
                final Hold h = HOLDS.get(i);
                if (h.stale && visible(h.kind)) {
                    replay(h);
                }
            }
        }
    }

    public static void skip(
            Hold h,
            List<int[][]> frames,
            AnimGpu.Entry gpu,
            int[][] data,
            int w,
            int ht,
            int x,
            int y,
            boolean blur,
            boolean clamp) {
        h.frames = frames;
        h.gpu = gpu;
        h.data = data;
        h.w = w;
        h.h = ht;
        h.x = x;
        h.y = y;
        h.blur = blur;
        h.clamp = clamp;
        h.stale = true;
    }

    private static void replay(Hold h) {
        h.stale = false;
        if ((h.gpu != null)
                && AnimGpu.available()
                && AnimGpu.frame(h.gpu, h.frames, h.data, h.w, h.h, h.x, h.y)) {
            return;
        }
        TextureUtil.upload(h.data, h.w, h.h, h.x, h.y, h.blur, h.clamp);
    }
}
