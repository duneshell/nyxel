package dev.apex.misc;

import net.minecraft.client.Minecraft;

public final class Quiet {
    private Quiet() {}

    public static volatile long terrainSeq;
    static int flags;
    private static long slotAt;
    private static int slotWas = -1;

    public static void flag(int bit) {
        flags |= 1 << bit;
    }

    static int take(Minecraft mc) {
        int f = flags;
        flags = 0;
        final net.minecraft.client.entity.particle.ParticleManager pm = mc.particleManager;
        if (pm != null) {
            final dev.apex.mixin.ParticleListAccessor a =
                    (dev.apex.mixin.ParticleListAccessor) (Object) pm;
            boolean any = !a.apex$emitters().isEmpty();
            for (int i = 0; !any && i < 4; i++) {
                final java.util.List<?>[] r = a.apex$particles()[i];
                for (int j = 0; !any && j < r.length; j++) {
                    any = r[j] != null && !r[j].isEmpty();
                }
            }
            if (any) {
                f |= 1 << 5;
            }
        }
        final net.minecraft.client.entity.living.player.ClientPlayerEntity p = mc.player;
        if (p != null) {
            if (p.handSwinging
                    || p.handSwingProgress != 0.0F
                    || p.lastHandSwingProgress != 0.0F
                    || p.isUsingItem()
                    || p.hurtTime != 0
                    || p.fishingBobber != null) {
                f |= 1 << 6;
            }
            final int slot = p.inventory.selectedSlot;
            final long now = System.nanoTime();
            if (slot != slotWas) {
                slotWas = slot;
                slotAt = now;
            }
            if (now - slotAt < 700_000_000L) {
                f |= 1 << 7;
            }
        }
        if (mc.world != null && mc.world.getRain(1.0F) > 0.0F) {
            f |= 1 << 8;
        }
        if (mc.options.debugEnabled) {
            f |= 1 << 9;
        }
        return f;
    }
}
