package dev.apex.misc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;

public final class NpcCheck {
    private NpcCheck() {}

    private static final int C = 1024;
    private static final int[] id = new int[C];
    private static final long[] stamp = new long[C];
    private static final boolean[] val = new boolean[C];

    public static boolean isNpc(Entity e) {
        if (!(e instanceof RemoteClientPlayerEntity) || e.time < 40) {
            return false;
        }
        final int eid = e.getNetworkId();
        final int slot = (eid * 0x9E3779B1) >>> 22 & (C - 1);
        final long now = System.nanoTime() >> 20;
        if (id[slot] == eid && now - stamp[slot] < 1000) {
            return val[slot];
        }
        final ClientPlayNetworkHandler h = Minecraft.getInstance().getNetworkHandler();
        final boolean npc = h != null && h.getOnlinePlayer(e.getUuid()) == null;
        if (id[slot] != eid) {
            sig[slot] = 0L;
            wake[slot] = 3;
            quiet[slot] = 0;
        }
        id[slot] = eid;
        stamp[slot] = now;
        val[slot] = npc;
        return npc;
    }

    private static final long[] sig = new long[C];
    private static final byte[] wake = new byte[C];
    private static final byte[] quiet = new byte[C];

    private static long bits(double d) {
        return Double.doubleToLongBits(d);
    }

    private static long item(net.minecraft.item.ItemStack st) {
        return st == null ? 0L : System.identityHashCode(st) * 31L + st.size;
    }

    public static long signature(Entity e) {
        long h = bits(e.x);
        h = h * 31 + bits(e.y);
        h = h * 31 + bits(e.z);
        h = h * 31 + Float.floatToIntBits(e.yaw);
        h = h * 31 + Float.floatToIntBits(e.pitch);
        if (e instanceof net.minecraft.entity.living.LivingEntity) {
            final net.minecraft.entity.living.LivingEntity l =
                    (net.minecraft.entity.living.LivingEntity) e;
            h = h * 31 + Float.floatToIntBits(l.headYaw);
            h = h * 31 + Float.floatToIntBits(l.bodyYaw);
            h = h * 31 + l.hurtTime * 7 + l.deathTime;
            h = h * 31 + item(l.getStackInHand());
            for (int i = 0; i < 4; i++) {
                h = h * 31 + item(l.getArmor(i));
            }
        }
        h =
                h * 31
                        + (e.isSneaking() ? 1 : 0)
                        + (e.isInvisible() ? 2 : 0)
                        + (e.vehicle != null ? 4 : 0);
        return h;
    }

    public static boolean skipTick(Entity e) {
        final int eid = e.getNetworkId();
        final int slot = (eid * 0x9E3779B1) >>> 22 & (C - 1);
        if (id[slot] != eid) {
            return false;
        }
        final long s = signature(e);
        if (s != sig[slot]) {
            sig[slot] = s;
            wake[slot] = 3;
            quiet[slot] = 0;
            return false;
        }
        if (wake[slot] > 0) {
            wake[slot]--;
            return false;
        }
        if (++quiet[slot] >= 20) {
            quiet[slot] = 0;
            return false;
        }
        return true;
    }

    private static final int[] iid = new int[C];
    private static final long[] isig = new long[C];
    private static final long[] isince = new long[C];
    private static final boolean[] iwas = new boolean[C];
    private static final int[] iframe = new int[C];

    public static boolean isStill(Entity e) {
        if (!(e instanceof RemoteClientPlayerEntity)) {
            return false;
        }
        final int eid = e.getNetworkId();
        final int slot = (eid * 0x9E3779B1) >>> 22 & (C - 1);
        final int fr = PlayerLod.frame();
        if (iid[slot] == eid && iframe[slot] == fr) {
            return iwas[slot];
        }
        final boolean tabNpc = isNpc(e);
        final long now = System.nanoTime() >> 20;
        final long s = signature(e);
        iframe[slot] = fr;
        if (iid[slot] != eid) {
            iid[slot] = eid;
            isig[slot] = s;
            isince[slot] = now;
            iwas[slot] = false;
        } else if (isig[slot] != s) {
            isig[slot] = s;
            isince[slot] = now;
        }
        final boolean still = tabNpc || (e.time >= 40 && now - isince[slot] > 3000);
        iwas[slot] = still;
        return still;
    }
}
