package dev.apex.misc;

public final class SiteMemo {
    private static final int CHECK = 256, CALM = 256, CALLS = 16;
    private static long frame, epoch;
    private static Object lastScreen, lastWorld;
    private static int lastW, lastH;

    private final String name;
    private final int slots;
    private final long[][] v;
    private final long[] askedAt = new long[CALLS], epochOf = new long[CALLS];
    private final boolean[] have = new boolean[CALLS], mismatch = new boolean[CALLS];
    private long frameOf = -1L;
    private int call, cur;
    private boolean always;
    private long calmSince;

    public SiteMemo(String name, int slots) {
        this.name = name;
        this.slots = slots;
        this.v = new long[CALLS][slots];
    }

    public static void frameEnd() {
        frame++;
        dev.apex.gl.QueryHook.frameEnd();
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final Object s = mc.screen, w = mc.world;
            if (s != lastScreen || w != lastWorld || mc.width != lastW || mc.height != lastH) {
                lastScreen = s;
                lastWorld = w;
                lastW = mc.width;
                lastH = mc.height;
                epoch++;
            }
        } catch (Throwable ignored) {
            epoch++;
        }
    }

    public boolean ask() {
        if (frameOf != frame) {
            frameOf = frame;
            call = 0;
        }
        cur = call++;
        if (cur >= CALLS) {
            cur = CALLS - 1;
            return true;
        }
        return always || !have[cur] || epochOf[cur] != epoch || frame - askedAt[cur] >= CHECK;
    }

    public void put(int slot, long value) {
        final long[] a = v[cur];
        if (have[cur] && epochOf[cur] == epoch && a[slot] != value) {
            mismatch[cur] = true;
        }
        a[slot] = value;
    }

    public void put(int slot, boolean value) {
        put(slot, value ? 1L : 0L);
    }

    public void done() {
        if (mismatch[cur]) {
            mismatch[cur] = false;
            always = true;
            calmSince = frame;
        } else if (always && frame - calmSince >= CALM) {
            always = false;
        }
        have[cur] = true;
        askedAt[cur] = frame;
        epochOf[cur] = epoch;
    }

    public long get(int slot) {
        return v[cur][slot];
    }

    public int getInt(int slot) {
        return (int) v[cur][slot];
    }

    public boolean getBool(int slot) {
        return v[cur][slot] != 0L;
    }
}
