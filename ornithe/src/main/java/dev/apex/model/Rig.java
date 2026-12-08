package dev.apex.model;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;

public final class Rig {
    private Rig() {
        for (int n = 0; n < 12; n++) {
            rot[n * 9] = rot[n * 9 + 4] = rot[n * 9 + 8] = 1.0F;
        }
    }

    private static final Map<HumanoidModel, Rig> RIGS = new WeakHashMap<>();

    private ModelPart[] parts;
    private int[] twin;
    private ModelBatch.Baked[] baked;
    private final float[] rot = new float[12 * 9];
    private final float[] ang = new float[12 * 3];

    private static Rig of(HumanoidModel m) {
        Rig r = RIGS.get(m);
        if (r == null) {
            r = new Rig();
            if (m instanceof PlayerModel) {
                final PlayerModel p = (PlayerModel) m;
                r.parts =
                        new ModelPart[] {
                            m.head,
                            m.body,
                            m.rightArm,
                            m.leftArm,
                            m.rightLeg,
                            m.leftLeg,
                            m.hat,
                            p.leftPants,
                            p.rightPants,
                            p.leftSleeve,
                            p.rightSleeve,
                            p.jacket
                        };
                r.twin = new int[] {-1, -1, -1, -1, -1, -1, -1, 5, 4, 3, 2, 1};
            } else {
                r.parts =
                        new ModelPart[] {
                            m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat
                        };
                r.twin = new int[] {-1, -1, -1, -1, -1, -1, -1};
            }
            boolean ok = true;
            for (ModelPart p : r.parts) {
                ok &= p != null && p.children == null;
            }
            if (!ok) {
                r.parts = null;
            }
            r.baked = r.parts == null ? null : new ModelBatch.Baked[r.parts.length];
            RIGS.put(m, r);
        }
        return r.parts == null ? null : r;
    }

    public static boolean render(
            HumanoidModel m, Entity e, float f, float g, float h, float i, float j, float k) {
        if ((!ModelBatch.active()) || m.isBaby) {
            return false;
        }
        final Rig r = of(m);
        if (r == null) {
            return false;
        }
        m.setAngles(f, g, h, i, j, k, e);
        final float[] base = ModelBatch.top();
        final float dy = e.isSneaking() ? 0.2F : 0.0F;
        final ModelPart[] ps = r.parts;
        for (int n = 0; n < ps.length; n++) {
            r.part(n, ps[n], k, base, dy);
        }
        return true;
    }

    private void part(int n, ModelPart p, float k, float[] m, float dy) {
        if (p.invisible || !p.visible || p.boxes.isEmpty()) {
            return;
        }
        ModelBatch.Baked b = baked[n];
        if (b == null || b.boxes != p.boxes.size() || b.scale != k) {
            b = baked[n] = ModelBatch.bake(p, k);
        }
        final int o = n * 9;
        final float rx = p.rotationX, ry = p.rotationY, rz = p.rotationZ;
        final float[] R = rot;
        final int t = twin[n];
        if (t >= 0 && ang[t * 3] == rx && ang[t * 3 + 1] == ry && ang[t * 3 + 2] == rz) {
            System.arraycopy(R, t * 9, R, o, 9);
        } else {
            final float cx = rx == 0.0F ? 1.0F : (float) Math.cos(rx),
                    sx = rx == 0.0F ? 0.0F : (float) Math.sin(rx);
            final float cy = ry == 0.0F ? 1.0F : (float) Math.cos(ry),
                    sy = ry == 0.0F ? 0.0F : (float) Math.sin(ry);
            final float cz = rz == 0.0F ? 1.0F : (float) Math.cos(rz),
                    sz = rz == 0.0F ? 0.0F : (float) Math.sin(rz);
            R[o] = cz * cy;
            R[o + 1] = cz * sy * sx - sz * cx;
            R[o + 2] = cz * sy * cx + sz * sx;
            R[o + 3] = sz * cy;
            R[o + 4] = sz * sy * sx + cz * cx;
            R[o + 5] = sz * sy * cx - cz * sx;
            R[o + 6] = -sy;
            R[o + 7] = cy * sx;
            R[o + 8] = cy * cx;
        }
        ang[n * 3] = rx;
        ang[n * 3 + 1] = ry;
        ang[n * 3 + 2] = rz;
        final float tx = p.translateX + p.pivotX * k,
                ty = p.translateY + p.pivotY * k + dy,
                tz = p.translateZ + p.pivotZ * k;
        final float px = m[0] * tx + m[4] * ty + m[8] * tz + m[12];
        final float py = m[1] * tx + m[5] * ty + m[9] * tz + m[13];
        final float pz = m[2] * tx + m[6] * ty + m[10] * tz + m[14];
        final float a0 = m[0] * R[o] + m[4] * R[o + 3] + m[8] * R[o + 6];
        final float a1 = m[0] * R[o + 1] + m[4] * R[o + 4] + m[8] * R[o + 7];
        final float a2 = m[0] * R[o + 2] + m[4] * R[o + 5] + m[8] * R[o + 8];
        final float a3 = m[1] * R[o] + m[5] * R[o + 3] + m[9] * R[o + 6];
        final float a4 = m[1] * R[o + 1] + m[5] * R[o + 4] + m[9] * R[o + 7];
        final float a5 = m[1] * R[o + 2] + m[5] * R[o + 5] + m[9] * R[o + 8];
        final float a6 = m[2] * R[o] + m[6] * R[o + 3] + m[10] * R[o + 6];
        final float a7 = m[2] * R[o + 1] + m[6] * R[o + 4] + m[10] * R[o + 7];
        final float a8 = m[2] * R[o + 2] + m[6] * R[o + 5] + m[10] * R[o + 8];
        final float[] src = b.v;
        final float[] d = ModelBatch.room(src.length);
        int w = ModelBatch.pos();
        for (int q = 0; q < src.length; q += 32) {
            final float nx0 = src[q + 5], ny0 = src[q + 6], nz0 = src[q + 7];
            final float nx = a0 * nx0 + a1 * ny0 + a2 * nz0;
            final float ny = a3 * nx0 + a4 * ny0 + a5 * nz0;
            final float nz = a6 * nx0 + a7 * ny0 + a8 * nz0;
            for (int v = q; v < q + 32; v += 8) {
                final float x = src[v], y = src[v + 1], z = src[v + 2];
                d[w] = a0 * x + a1 * y + a2 * z + px;
                d[w + 1] = a3 * x + a4 * y + a5 * z + py;
                d[w + 2] = a6 * x + a7 * y + a8 * z + pz;
                d[w + 3] = src[v + 3];
                d[w + 4] = src[v + 4];
                d[w + 5] = nx;
                d[w + 6] = ny;
                d[w + 7] = nz;
                w += 8;
            }
        }
        ModelBatch.wrote(w);
    }
}
