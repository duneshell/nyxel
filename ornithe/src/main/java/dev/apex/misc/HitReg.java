package dev.apex.misc;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;

public final class HitReg {
    private HitReg() {}

    private static final Int2LongOpenHashMap PENDING = new Int2LongOpenHashMap();
    private static final boolean[] LAST = new boolean[50];
    private static int n, head;
    public static double confirmMs;

    public static void attack(Entity e) {
        if (!(e instanceof PlayerEntity) || e == Minecraft.getInstance().player) {
            return;
        }
        final long now = System.nanoTime();
        expire(now);
        if (!PENDING.containsKey(e.getNetworkId())) {
            PENDING.put(e.getNetworkId(), now);
        }
    }

    public static void hurt(int id) {
        final long now = System.nanoTime();
        if (PENDING.containsKey(id)) {
            final long t = PENDING.remove(id);
            confirmMs += ((now - t) / 1.0e6 - confirmMs) * (n == 0 ? 1.0 : 0.1);
            record(true);
        }
    }

    public static void expire(long now) {
        if (PENDING.isEmpty()) {
            return;
        }
        final long window = (long) ((ping() + 400.0) * 1.0e6);
        final var it = PENDING.int2LongEntrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getLongValue() > window) {
                it.remove();
                record(false);
            }
        }
    }

    private static void record(boolean hit) {
        LAST[head] = hit;
        head = (head + 1) % LAST.length;
        if (n < LAST.length) {
            n++;
        }
    }

    public static int percent() {
        if (n == 0) {
            return -1;
        }
        int h = 0;
        for (int i = 0; i < n; i++) {
            h += LAST[i] ? 1 : 0;
        }
        return h * 100 / n;
    }

    public static int samples() {
        return n;
    }

    public static int ping() {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.getNetworkHandler() == null || mc.player == null) {
            return -1;
        }
        final net.minecraft.client.network.PlayerInfo info =
                mc.getNetworkHandler().getOnlinePlayer(mc.player.getUuid());
        return info == null ? -1 : info.getPing();
    }
}
