package dev.apex.misc;

import dev.apex.ApexConfig;
import net.minecraft.entity.Entity;

public final class ParticleCull {
    private ParticleCull() {}

    private static double ex, ey, ez, lx, ly, lz, maxD2;
    private static boolean on;

    public static void begin(Entity view, float pt) {
        on = view != null;
        if (!on) {
            return;
        }
        ex = view.prevX + (view.x - view.prevX) * pt;
        ey = view.prevY + (view.y - view.prevY) * pt + view.getEyeHeight();
        ez = view.prevZ + (view.z - view.prevZ) * pt;
        double yaw = Math.toRadians(view.yaw);
        double pitch = Math.toRadians(view.pitch);
        double cp = Math.cos(pitch);
        lx = -Math.sin(yaw) * cp;
        ly = -Math.sin(pitch);
        lz = Math.cos(yaw) * cp;
        double d = LoadGovernor.particleDistance(ApexConfig.particleMaxDistance);
        maxD2 = d * d;
    }

    public static boolean dropFar(Entity p) {
        if (!on || LoadGovernor.level() == 0) {
            return false;
        }
        double dx = p.x - ex, dy = p.y - ey, dz = p.z - ez;
        return dx * dx + dy * dy + dz * dz > maxD2 * 1.5625;
    }

    public static boolean visible(Entity p) {
        if (!on) {
            return true;
        }
        double dx = p.x - ex, dy = p.y - ey, dz = p.z - ez;
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > maxD2) {
            return false;
        }
        return dx * lx + dy * ly + dz * lz > -0.75;
    }
}
