package dev.apex.misc;

import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

import java.util.Arrays;

public final class PlayerLod {
    private PlayerLod() {}

    private static final int MAXP = 512;
    private static float[] cur = new float[MAXP];
    private static float[] prev = new float[MAXP];
    private static final float[] sorted = new float[MAXP];
    private static int curN;
    private static int frame = 1;
    private static float rankSq = Float.MAX_VALUE;

    private static final int C = 1024;
    private static final int[] cId = new int[C];
    private static final int[] cFrame = new int[C];
    private static final byte[] cTier = new byte[C];

    public static int frame() {
        return frame;
    }

    public static void frameStart() {
        final float[] t = prev;
        prev = cur;
        cur = t;
        final int n = Math.min(curN, MAXP);
        curN = 0;
        frame++;
        SkinAsync.drain();
        LoadGovernor.frame();
        NpcPose.purge(frame);
        StillCache.frame(frame);
        final int k = ApexConfig.crowdFull;
        if (n > k) {
            System.arraycopy(prev, 0, sorted, 0, n);
            Arrays.sort(sorted, 0, n);
            rankSq = sorted[k - 1];
        } else {
            rankSq = Float.MAX_VALUE;
        }
    }

    public static int tier(Entity p) {
        final int id = p.getNetworkId();
        final int slot = (id * 0x9E3779B1) >>> 22 & (C - 1);
        if (cFrame[slot] == frame && cId[slot] == id) {
            return cTier[slot];
        }
        final Entity view = Minecraft.getInstance().getCamera();
        int tier = 0;
        if (view != null && view != p && NpcCheck.isStill(p)) {
            final double dx = p.x - view.x, dy = p.y - view.y, dz = p.z - view.z;
            final double d2 = dx * dx + dy * dy + dz * dz;
            final int full = ApexConfig.npcFull, mid = ApexConfig.npcMid;
            tier = d2 <= (double) full * full ? 0 : (d2 <= (double) mid * mid ? 4 : 3);
        } else if (view != null && view != p) {
            final double dx = p.x - view.x, dy = p.y - view.y, dz = p.z - view.z;
            final float d2 = (float) (dx * dx + dy * dy + dz * dz);
            if (curN < MAXP) {
                cur[curN++] = d2;
            }
            final float near = ApexConfig.crowdNear;
            if (d2 > near * near && d2 > rankSq) {
                tier = 2;
            }
        }
        cId[slot] = id;
        cFrame[slot] = frame;
        cTier[slot] = (byte) tier;
        return tier;
    }
}
