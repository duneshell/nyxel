package dev.apex.misc;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.entity.Entity;

public final class Snap {
    private Snap() {}

    private static final double W = 25.0;

    private static final class E {
        double x, y, z, vx, vy, vz;
        long at;
    }

    private static final Int2ObjectOpenHashMap<E> MAP = new Int2ObjectOpenHashMap<>();
    private static final double[] OUT = new double[6];
    private static Object world;
    public static double bx, by, bz;

    public static void before(Entity e) {
        bx = e.x;
        by = e.y;
        bz = e.z;
    }

    public static void after(Entity e) {
        if (!NetLerp.on() || e.world == null || !e.world.isClient) {
            return;
        }
        if (e.world != world) {
            world = e.world;
            MAP.clear();
        }
        final double f = NetLerp.pt,
                dx = (bx - e.x) * f,
                dy = (by - e.y) * f,
                dz = (bz - e.z) * f,
                d2 = dx * dx + dy * dy + dz * dz;
        if (d2 < 1.0e-8 || d2 > 16.0) {
            return;
        }
        if (MAP.size() > 512) {
            MAP.clear();
        }
        E s = MAP.get(e.getNetworkId());
        final long now = NetLerp.now();
        if (s == null) {
            s = new E();
            MAP.put(e.getNetworkId(), s);
        } else {
            at(s, now);
            s.x = OUT[0];
            s.y = OUT[1];
            s.z = OUT[2];
            s.vx = OUT[3];
            s.vy = OUT[4];
            s.vz = OUT[5];
        }
        s.x += dx;
        s.y += dy;
        s.z += dz;
        s.at = now;
    }

    private static void at(E s, long t) {
        final double u = Math.max(0.0, (t - s.at) / 1.0e9), e = Math.exp(-W * u);
        double k = s.vx + W * s.x;
        OUT[0] = (s.x + k * u) * e;
        OUT[3] = (s.vx - W * k * u) * e;
        k = s.vy + W * s.y;
        OUT[1] = (s.y + k * u) * e;
        OUT[4] = (s.vy - W * k * u) * e;
        k = s.vz + W * s.z;
        OUT[2] = (s.z + k * u) * e;
        OUT[5] = (s.vz - W * k * u) * e;
    }

    public static double[] offset(Entity e) {
        final E s = MAP.isEmpty() ? null : MAP.get(e.getNetworkId());
        if (s == null) {
            return null;
        }
        at(s, NetLerp.now());
        if (Math.abs(OUT[0]) + Math.abs(OUT[1]) + Math.abs(OUT[2]) < 1.0e-4) {
            MAP.remove(e.getNetworkId());
            return null;
        }
        return OUT;
    }
}
