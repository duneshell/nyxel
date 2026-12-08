package dev.apex.misc;

import net.minecraft.entity.Entity;

/**
 * Remembers which entities were drawn in the last frames. Never decides whether an entity is drawn.
 */
public final class FirstSight {
    private FirstSight() {}

    private static final int DS = 8192;
    private static final int[] drawnId = new int[DS], drawnFrame = new int[DS];

    public static boolean drawnRecently(Entity e) {
        final int id = e.getNetworkId();
        final int s = (id * 0x9E3779B1) >>> 19;
        return drawnId[s] == id && PlayerLod.frame() - drawnFrame[s] <= 4;
    }

    public static void drawBegin(Entity e) {
        final int id = e.getNetworkId();
        final int s = (id * 0x9E3779B1) >>> 19;
        drawnId[s] = id;
        drawnFrame[s] = PlayerLod.frame();
    }
}
