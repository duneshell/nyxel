package dev.apex.misc;

import dev.apex.cull.CullEngine;
import dev.apex.cull.Cullable;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.GuardianRenderer;
import net.minecraft.client.render.entity.MobRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.util.math.Box;

public final class Visibility {
    private Visibility() {}

    private static final int C = 256;
    private static final Class<?>[] keys = new Class<?>[C];
    private static final byte[] kinds = new byte[C];
    private static Object dispatcher;
    private static final byte[] hint = new byte[4096];

    private static byte classify(EntityRenderDispatcher disp, Entity e) {
        final Object r = disp.getRenderer(e);
        if (r == null) {
            return 4;
        }
        if (!r.getClass().getName().startsWith("net.minecraft.") || r instanceof GuardianRenderer) {
            return 3;
        }
        return r instanceof MobRenderer ? (byte) 2 : (byte) 1;
    }

    /** The entity whose model the last test() hid by occlusion: its name tag is still drawn. */
    public static Entity tagOnly;

    public static boolean test(
            EntityRenderDispatcher disp, Entity e, Culler culler, double x, double y, double z) {
        tagOnly = null;
        byte kind;
        if (e instanceof ClientPlayerEntity) {
            kind = 1;
        } else {
            if (dispatcher != disp) {
                dispatcher = disp;
                java.util.Arrays.fill(keys, null);
            }
            final Class<?> k = e.getClass();
            final int slot = (System.identityHashCode(k) * 0x9E3779B1) >>> 24;
            if (keys[slot] != k) {
                kinds[slot] = classify(disp, e);
                keys[slot] = k;
            }
            kind = kinds[slot];
        }
        if (kind == 3) {
            return disp.shouldRender(e, culler, x, y, z);
        }
        if (kind == 4) {
            return false;
        }
        if (!defaultTest(e, culler, x, y, z)) {
            return kind == 2
                    && e instanceof MobEntity
                    && ((MobEntity) e).isLeashed()
                    && disp.shouldRender(e, culler, x, y, z);
        }
        final boolean occluded =
                CullEngine.I.isActive() && ((Cullable) (Object) e).apex$isCulled()
                        || !dev.apex.mc.Renderer.entityVisible(e);
        if (dev.apex.cull.EntityMask.verdict(true, occluded) == dev.apex.cull.EntityMask.TAG_ONLY) {
            tagOnly = e;
            return false;
        }
        return true;
    }

    static boolean defaultTest(Entity e, Culler culler, double x, double y, double z) {
        final double dx = e.x - x, dy = e.y - y, dz = e.z - z;
        if (!e.isWithinViewDistance(dx * dx + dy * dy + dz * dz)) {
            return false;
        }
        if (e.ignoreCameraFrustum) {
            return true;
        }
        final Box box = e.getShape();
        final boolean bad = box.isInvalid() || box.getAverageSideLength() == 0.0;
        if (culler instanceof dev.apex.mixin.FrustumCullerAccessor) {
            final dev.apex.mixin.FrustumCullerAccessor a =
                    (dev.apex.mixin.FrustumCullerAccessor) culler;
            return bad
                    ? box(
                            a,
                            e.x - 2.0,
                            e.y - 2.0,
                            e.z - 2.0,
                            e.x + 2.0,
                            e.y + 2.0,
                            e.z + 2.0,
                            e.getNetworkId())
                    : box(
                            a,
                            box.minX,
                            box.minY,
                            box.minZ,
                            box.maxX,
                            box.maxY,
                            box.maxZ,
                            e.getNetworkId());
        }
        return culler.isVisible(
                bad
                        ? new Box(e.x - 2.0, e.y - 2.0, e.z - 2.0, e.x + 2.0, e.y + 2.0, e.z + 2.0)
                        : box);
    }

    private static boolean box(
            dev.apex.mixin.FrustumCullerAccessor a,
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            int id) {
        final float[][] pl = a.apex$frustum().frustum;
        final double cx = a.apex$x(), cy = a.apex$y(), cz = a.apex$z();
        final double x0 = minX - cx, y0 = minY - cy, z0 = minZ - cz;
        final double x1 = maxX - cx, y1 = maxY - cy, z1 = maxZ - cz;
        final int slot = (id * 0x9E3779B1) >>> 20;
        final int first = hint[slot];
        for (int n = 0; n < 6; n++) {
            final int j = n == 0 ? first : (n <= first ? n - 1 : n);
            final float[] p = pl[j];
            final double d =
                    p[0] * (p[0] > 0.0F ? x1 : x0)
                            + p[1] * (p[1] > 0.0F ? y1 : y0)
                            + p[2] * (p[2] > 0.0F ? z1 : z0)
                            + p[3];
            if (!(d > 0.0)) {
                hint[slot] = (byte) j;
                return false;
            }
        }
        return true;
    }
}
