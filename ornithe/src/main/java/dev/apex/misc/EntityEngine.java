package dev.apex.misc;

import dev.apex.mixin.ModelBoxAccessor;
import dev.apex.mixin.ModelQuadAccessor;
import dev.apex.mixin.PlayerCapeAccessor;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.Quad;
import net.minecraft.client.render.model.Vertex;
import net.minecraft.client.render.model.entity.ArmorStandArmorModel;
import net.minecraft.client.render.model.entity.ArmorStandModel;
import net.minecraft.client.render.model.entity.BatModel;
import net.minecraft.client.render.model.entity.BlazeModel;
import net.minecraft.client.render.model.entity.BoatModel;
import net.minecraft.client.render.model.entity.ChickenModel;
import net.minecraft.client.render.model.entity.CowModel;
import net.minecraft.client.render.model.entity.CreeperModel;
import net.minecraft.client.render.model.entity.EndermanModel;
import net.minecraft.client.render.model.entity.EndermiteModel;
import net.minecraft.client.render.model.entity.GhastModel;
import net.minecraft.client.render.model.entity.GuardianModel;
import net.minecraft.client.render.model.entity.HorseModel;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.IronGolemModel;
import net.minecraft.client.render.model.entity.LeashModel;
import net.minecraft.client.render.model.entity.MagmaCubeModel;
import net.minecraft.client.render.model.entity.MinecartModel;
import net.minecraft.client.render.model.entity.OcelotModel;
import net.minecraft.client.render.model.entity.PigModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.model.entity.QuadrupedModel;
import net.minecraft.client.render.model.entity.RabbitModel;
import net.minecraft.client.render.model.entity.SheepFurModel;
import net.minecraft.client.render.model.entity.SheepModel;
import net.minecraft.client.render.model.entity.SilverfishModel;
import net.minecraft.client.render.model.entity.SkeletonModel;
import net.minecraft.client.render.model.entity.SlimeModel;
import net.minecraft.client.render.model.entity.SnowGolemModel;
import net.minecraft.client.render.model.entity.SpiderModel;
import net.minecraft.client.render.model.entity.SquidModel;
import net.minecraft.client.render.model.entity.VillagerModel;
import net.minecraft.client.render.model.entity.WitchModel;
import net.minecraft.client.render.model.entity.WitherModel;
import net.minecraft.client.render.model.entity.WolfModel;
import net.minecraft.client.render.model.entity.ZombieModel;
import net.minecraft.client.render.model.entity.ZombieVillagerModel;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;

public final class EntityEngine {
    private EntityEngine() {}

    /**
     * Vanilla divides by the float constant 180F / (float) Math.PI = 57.295776f, one ulp from
     * (float) (180.0 / Math.PI).
     */
    private static final float DEG = 180.0F / (float) Math.PI;

    private static final int STRIDE = 8;

    private static final class Skel {
        ModelPart[] parts;
        float[][] verts;
        int total;
        int kind;
        int[] parent;
        float[] mat;
        int headParts;
        float babyHeadY, babyHeadZ, babyHeadScale = 1.0F;
        float preY;
        int variantId;
        int[] grp;
        float[] gp = new float[6 * 3];
        boolean[] hide;
        int[] idx;
        boolean[] yxz;
    }

    private static final IdentityHashMap<Model, Skel> SKELS = new IdentityHashMap<>();
    private static boolean failed;
    private static FloatBuffer buf = BufferUtils.createFloatBuffer(4096 * STRIDE);
    private static float[] work = new float[4096 * STRIDE];

    public static boolean failed() {
        return failed;
    }

    /**
     * The part list and baby constants of a model, without its meshes (those need the mixin
     * accessors). Null for tree models and unknown ones.
     */
    private static Skel skeleton(Model m) {
        final Skel s = new Skel();
        final Class<?> c = m.getClass();
        if (c == QuadrupedModel.class || c == PigModel.class || c == CowModel.class) {
            final QuadrupedModel q = (QuadrupedModel) m;
            s.kind = 0;
            s.parts =
                    new ModelPart[] {
                        q.head,
                        q.body,
                        q.backRightLeg,
                        q.backLeftLeg,
                        q.frontRightLeg,
                        q.frontLeftLeg
                    };
            s.babyHeadY = c == PigModel.class ? 4.0F : 8.0F;
            s.babyHeadZ = c == CowModel.class ? 6.0F : 4.0F;
            s.headParts = 1;
        } else if (c == ChickenModel.class) {
            final ChickenModel q = (ChickenModel) m;
            s.kind = 1;
            s.parts =
                    new ModelPart[] {
                        q.head,
                        q.beak,
                        q.waddle,
                        q.body,
                        q.rightLeg,
                        q.leftLeg,
                        q.rightWing,
                        q.leftWing
                    };
            s.babyHeadY = 5.0F;
            s.babyHeadZ = 2.0F;
            s.headParts = 3;
        } else if (c == HumanoidModel.class
                || c == PlayerModel.class
                || c == ZombieModel.class
                || c == ZombieVillagerModel.class
                || c == SkeletonModel.class
                || c == EndermanModel.class
                || c == ArmorStandArmorModel.class) {
            final HumanoidModel q = (HumanoidModel) m;
            if (c == PlayerModel.class) {
                final PlayerModel pm = (PlayerModel) m;
                s.kind = 3;
                s.parts =
                        new ModelPart[] {
                            q.head,
                            q.body,
                            q.rightArm,
                            q.leftArm,
                            q.rightLeg,
                            q.leftLeg,
                            q.hat,
                            pm.leftPants,
                            pm.rightPants,
                            pm.leftSleeve,
                            pm.rightSleeve,
                            pm.jacket
                        };
            } else {
                s.kind = c == HumanoidModel.class ? 2 : 4;
                s.parts =
                        new ModelPart[] {
                            q.head, q.body, q.rightArm, q.leftArm, q.rightLeg, q.leftLeg, q.hat
                        };
            }
            s.headParts = 1;
            s.babyHeadScale = 0.75F;
            s.babyHeadY = 16.0F;
            s.babyHeadZ = 0.0F;
        } else if (c == SheepModel.class || c == SheepFurModel.class) {
            final QuadrupedModel q = (QuadrupedModel) m;
            s.kind = 5;
            s.parts =
                    new ModelPart[] {
                        q.head,
                        q.body,
                        q.backRightLeg,
                        q.backLeftLeg,
                        q.frontRightLeg,
                        q.frontLeftLeg
                    };
            s.babyHeadY = 8.0F;
            s.babyHeadZ = 4.0F;
            s.headParts = 1;
        } else {
            return null;
        }
        return s;
    }

    /**
     * For the oracle tests, which cannot build meshes: registers the model's skeleton so the pose
     * code runs on it.
     */
    static boolean plant(Model m) {
        final Skel s = skeleton(m);
        if (s != null) {
            SKELS.put(m, s);
        }
        return s != null;
    }

    private static Skel build(Model m) {
        final Skel s = skeleton(m);
        if (s == null) {
            return isTreeModel(m.getClass()) ? buildTree(m) : null;
        }
        s.verts = new float[s.parts.length][];
        for (int p = 0; p < s.parts.length; p++) {
            final ModelPart part = s.parts[p];
            if (part.children != null && !part.children.isEmpty()) {
                return null;
            }
            final float[] a = mesh(part);
            if (a == null) {
                return null;
            }
            s.verts[p] = a;
            s.total += a.length / STRIDE;
        }
        return s;
    }

    static float[] mesh(ModelPart part) {
        final float[] a = new float[part.boxes.size() * 24 * STRIDE];
        int at = 0;
        for (Box box : part.boxes) {
            for (Quad quad : ((ModelBoxAccessor) (Object) box).apex$faces()) {
                final Vertex[] v = quad.vertices;
                if (v.length != 4) {
                    return null;
                }
                final Vec3d e1 = v[1].pos.subtractFrom(v[0].pos);
                final Vec3d e2 = v[1].pos.subtractFrom(v[2].pos);
                final Vec3d n = e2.cross(e1).normalize();
                float nx = (float) n.x, ny = (float) n.y, nz = (float) n.z;
                if (((ModelQuadAccessor) (Object) quad).apex$flipNormal()) {
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                }
                for (int j = 0; j < 4; j++) {
                    a[at] = (float) v[j].pos.x;
                    a[at + 1] = (float) v[j].pos.y;
                    a[at + 2] = (float) v[j].pos.z;
                    a[at + 3] = v[j].u;
                    a[at + 4] = v[j].v;
                    a[at + 5] = nx;
                    a[at + 6] = ny;
                    a[at + 7] = nz;
                    at += STRIDE;
                }
            }
        }
        return a;
    }

    private static boolean isTreeModel(Class<?> c) {
        return c == BatModel.class
                || c == BlazeModel.class
                || c == CreeperModel.class
                || c == EndermiteModel.class
                || c == GuardianModel.class
                || c == IronGolemModel.class
                || c == MagmaCubeModel.class
                || c == SilverfishModel.class
                || c == SlimeModel.class
                || c == SnowGolemModel.class
                || c == SpiderModel.class
                || c == SquidModel.class
                || c == VillagerModel.class
                || c == WitchModel.class
                || c == WitherModel.class
                || c == GhastModel.class
                || c == BoatModel.class
                || c == MinecartModel.class
                || c == OcelotModel.class
                || c == RabbitModel.class
                || c == WolfModel.class
                || c == ArmorStandModel.class
                || c == LeashModel.class
                || c == HorseModel.class
                || c == net.minecraft.client.render.model.block.entity.SkullModel.class
                || c == net.minecraft.client.render.model.block.entity.HumanoidSkullModel.class;
    }

    private static Skel buildTree(Model m) {
        final Skel s = new Skel();
        s.kind = 10;
        final Set<ModelPart> children =
                java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart p : m.parts) {
            if (p.children != null) {
                children.addAll(p.children);
            }
        }
        final List<ModelPart> nodes = new ArrayList<>();
        final List<Integer> parents = new ArrayList<>();
        final Class<?> mc = m.getClass();
        final List<ModelPart> roots;
        if (mc == ArmorStandModel.class) {
            final ArmorStandModel a = (ArmorStandModel) m;
            roots =
                    java.util.Arrays.asList(
                            a.head,
                            a.body,
                            a.rightArm,
                            a.leftArm,
                            a.rightLeg,
                            a.leftLeg,
                            a.hat,
                            a.rightBodyStick,
                            a.leftBodyStick,
                            a.shoulderStick,
                            a.basePlate);
            s.variantId = 4;
        } else {
            roots = m.parts;
        }
        if (mc == GhastModel.class) {
            s.preY = 0.6F;
        }
        if (mc == OcelotModel.class) s.variantId = 1;
        if (mc == RabbitModel.class) s.variantId = 2;
        if (mc == WolfModel.class) s.variantId = 3;
        if (mc == HorseModel.class) s.variantId = 5;
        for (ModelPart p : roots) {
            if (children.contains(p)) {
                continue;
            }
            if (m instanceof CreeperModel && p == ((CreeperModel) m).largeHead) {
                continue;
            }
            flatten(p, -1, nodes, parents);
        }
        init(s, nodes, parents);
        if (mc == WolfModel.class) {
            if (s.parts.length != 8) {
                return null;
            }
            s.yxz = new boolean[8];
            s.yxz[0] = true;
            s.yxz[7] = true;
        }
        if (mc == MinecartModel.class && s.parts.length != 6) {
            return null;
        }
        s.idx = new int[m.parts.size()];
        for (int i = 0; i < s.idx.length; i++) {
            s.idx[i] = -1;
            for (int j = 0; j < s.parts.length; j++) {
                if (s.parts[j] == m.parts.get(i)) {
                    s.idx[i] = j;
                    break;
                }
            }
        }
        if (s.variantId == 5 && (s.parts.length != 39 || s.idx.length != 39)) {
            return null;
        }
        if ((s.variantId == 1 && s.parts.length != 8)
                || (s.variantId == 2 && s.parts.length != 12)
                || (s.variantId == 4 && s.parts.length != 11)) {
            return null;
        }
        return fill(s) ? s : null;
    }

    private static void init(Skel s, List<ModelPart> nodes, List<Integer> parents) {
        s.parts = nodes.toArray(new ModelPart[0]);
        s.parent = new int[s.parts.length];
        for (int i = 0; i < s.parent.length; i++) {
            s.parent[i] = parents.get(i);
        }
        s.mat = new float[s.parts.length * 12];
        s.verts = new float[s.parts.length][];
        s.grp = new int[s.parts.length];
        java.util.Arrays.fill(s.grp, -1);
        s.hide = new boolean[s.parts.length];
    }

    private static boolean fill(Skel s) {
        for (int i = 0; i < s.parts.length; i++) {
            s.verts[i] = mesh(s.parts[i]);
            if (s.verts[i] == null) {
                return false;
            }
            s.total += s.verts[i].length / STRIDE;
        }
        return true;
    }

    private static void flatten(
            ModelPart p, int parent, List<ModelPart> nodes, List<Integer> parents) {
        final int me = nodes.size();
        nodes.add(p);
        parents.add(parent);
        if (p.children != null) {
            for (ModelPart c : p.children) {
                flatten(c, me, nodes, parents);
            }
        }
    }

    public static boolean render(
            Object self, Entity entity, float f, float g, float h, float i, float j, float k) {
        if (failed) {
            return false;
        }
        try {
            final Class<?> sc = self.getClass();
            if (sc == net.minecraft.client.render.model.block.entity.SkullModel.class
                    || sc
                            == net.minecraft.client.render.model.block.entity.HumanoidSkullModel
                                    .class) {
                if (!Tableau.capturing) {
                    return false;
                }
                if (Legion.tryQueue(self, entity, f, g, h, i, j, k)) {
                    return true;
                }
                if (!Tableau.shadowCapturing) {
                    Tableau.capMiss++;
                }
                return false;
            }
            if (Legion.tryQueue(self, entity, f, g, h, i, j, k)) {
                return true;
            }
            if (Tableau.capturing && !Tableau.shadowCapturing) {
                Tableau.capMiss++;
            }
            final Model model = (Model) self;
            Skel s = SKELS.get(model);
            if (s == null) {
                if (SKELS.containsKey(model)) {
                    return false;
                }
                s = build(model);
                SKELS.put(model, s);
                if (s == null) {
                    return false;
                }
            }
            final int n = pose(s, model, entity, f, g, h, i, j, k, null, 0);
            if (n > 0) {
                if (Tableau.shadowCapturing) {
                    HitchShadow.recordModel(work, n, STRIDE);
                }
                if (Tableau.capturing
                        || !Legion.on()
                        || !Legion.cpuPosed(
                                work,
                                n,
                                entity instanceof net.minecraft.entity.living.LivingEntity
                                        && (((net.minecraft.entity.living.LivingEntity) entity)
                                                                .hurtTime
                                                        != 0
                                                || ((net.minecraft.entity.living.LivingEntity)
                                                                        entity)
                                                                .deathTime
                                                        != 0))) {
                    draw(n);
                }
            }
            return true;
        } catch (Throwable t) {
            failed = true;
            dev.apex.Apex.LOG.warn("Entity engine switched off, vanilla model code runs again", t);
            return false;
        }
    }

    private static int pose(
            Skel s,
            Model model,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float[] bo,
            int bat) {
        if (bo == null && work.length < s.total * STRIDE) {
            work = new float[s.total * STRIDE];
        }
        if (s.kind == 10) {
            if (model instanceof MinecartModel) {
                ((MinecartModel) model).parts[5].pivotY = 4.0F - h;
            }
            if (rePose
                    && entity instanceof net.minecraft.entity.living.LivingEntity
                    && (model instanceof WolfModel
                            || model instanceof IronGolemModel
                            || model instanceof OcelotModel
                            || model instanceof HorseModel
                            || model instanceof WitherModel)) {
                model.renderMobAnimation(
                        (net.minecraft.entity.living.LivingEntity) entity, f, g, posePt);
            }
            model.setAngles(f, g, h, i, j, k, entity);
            if (s.variantId != 0) {
                variant(s, model, entity, k);
            }
            return poseTree(s, k, bo, bat);
        }
        final int count = s.parts.length;
        if (bo != null && memoGet(s, model, entity, f, g, h, i, j, k, bo, bat)) {
            maskHidden(s, bo, bat);
            return count;
        }
        final float[] rx = new float[count], ry = new float[count], rz = new float[count];
        final boolean baby = model.isBaby;
        final int firstBodyPart = s.headParts;
        if (s.kind == 0) {
            final float headX = j / DEG, headY = i / DEG;
            rx[0] = headX;
            ry[0] = headY;
            rx[1] = (float) (Math.PI / 2);
            rx[2] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
            rx[3] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rx[4] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rx[5] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
        } else if (s.kind == 1) {
            final float headX = j / DEG, headY = i / DEG;
            for (int p = 0; p < 3; p++) {
                rx[p] = headX;
                ry[p] = headY;
            }
            rx[3] = (float) (Math.PI / 2);
            rx[4] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
            rx[5] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rz[6] = h;
            rz[7] = -h;
        } else {
            if (s.kind == 4 || s.kind == 5) {
                if (rePose
                        && s.kind == 5
                        && entity
                                instanceof
                                net.minecraft.entity.living.mob.passive.animal.SheepEntity) {
                    model.renderMobAnimation(
                            (net.minecraft.entity.living.LivingEntity) entity, f, g, posePt);
                }
                model.setAngles(f, g, h, i, j, k, entity);
            } else {
                humanoid(s, model, entity, f, g, h, i, j);
            }
            for (int p = 0; p < count; p++) {
                rx[p] = s.parts[p].rotationX;
                ry[p] = s.parts[p].rotationY;
                rz[p] = s.parts[p].rotationZ;
            }
        }
        final boolean sneakShift =
                !baby && (s.kind >= 2 && s.kind <= 4) && entity != null && entity.isSneaking();

        int out = 0;
        for (int p = 0; p < count; p++) {
            final ModelPart part = s.parts[p];
            if (bo == null && (part.invisible || !part.visible)) {
                continue;
            }
            final float cx = rx[p] == 0.0F ? 1.0F : (float) Math.cos(rx[p]),
                    sx = rx[p] == 0.0F ? 0.0F : (float) Math.sin(rx[p]);
            final float cy = ry[p] == 0.0F ? 1.0F : (float) Math.cos(ry[p]),
                    sy = ry[p] == 0.0F ? 0.0F : (float) Math.sin(ry[p]);
            final float cz = rz[p] == 0.0F ? 1.0F : (float) Math.cos(rz[p]),
                    sz = rz[p] == 0.0F ? 0.0F : (float) Math.sin(rz[p]);
            final float m00 = cz * cy, m01 = cz * sy * sx - sz * cx, m02 = cz * sy * cx + sz * sx;
            final float m10 = sz * cy, m11 = sz * sy * sx + cz * cx, m12 = sz * sy * cx - cz * sx;
            final float m20 = -sy, m21 = cy * sx, m22 = cy * cx;
            final float tx = part.pivotX * k + part.translateX;
            final float ty = part.pivotY * k + part.translateY;
            final float tz = part.pivotZ * k + part.translateZ;

            float sc = 1.0F, ox0 = tx, oy0 = ty + (sneakShift ? 0.2F : 0.0F), oz0 = tz;
            if (baby) {
                if (p < firstBodyPart) {
                    sc = s.babyHeadScale;
                    oy0 += s.babyHeadY * k;
                    oz0 += s.babyHeadZ * k;
                } else {
                    sc = 0.5F;
                    oy0 += 24.0F * k;
                }
                ox0 *= sc;
                oy0 *= sc;
                oz0 *= sc;
            }
            final float q = sc * k;
            final float a00 = m00 * q, a01 = m01 * q, a02 = m02 * q;
            final float a10 = m10 * q, a11 = m11 * q, a12 = m12 * q;
            final float a20 = m20 * q, a21 = m21 * q, a22 = m22 * q;
            if (bo != null) {
                final int o = bat + p * 12;
                bo[o] = a00;
                bo[o + 1] = a01;
                bo[o + 2] = a02;
                bo[o + 3] = ox0;
                bo[o + 4] = a10;
                bo[o + 5] = a11;
                bo[o + 6] = a12;
                bo[o + 7] = oy0;
                bo[o + 8] = a20;
                bo[o + 9] = a21;
                bo[o + 10] = a22;
                bo[o + 11] = oz0;
                continue;
            }
            final float[] a = s.verts[p];
            final float[] w = work;
            for (int at = 0; at < a.length; at += STRIDE) {
                final float x = a[at], y = a[at + 1], z = a[at + 2];
                final float nx = a[at + 5], ny = a[at + 6], nz = a[at + 7];
                w[out] = a00 * x + a01 * y + a02 * z + ox0;
                w[out + 1] = a10 * x + a11 * y + a12 * z + oy0;
                w[out + 2] = a20 * x + a21 * y + a22 * z + oz0;
                w[out + 3] = a[at + 3];
                w[out + 4] = a[at + 4];
                w[out + 5] = m00 * nx + m01 * ny + m02 * nz;
                w[out + 6] = m10 * nx + m11 * ny + m12 * nz;
                w[out + 7] = m20 * nx + m21 * ny + m22 * nz;
                out += STRIDE;
            }
        }
        if (bo != null) {
            memoPut(s, model, entity, f, g, h, i, j, k, bo, bat);
            maskHidden(s, bo, bat);
        }
        return bo != null ? count : out / STRIDE;
    }

    private static final int MEMO = 64;
    private static final Object[] memoModel = new Object[MEMO];
    private static final Entity[] memoEntity = new Entity[MEMO];
    private static final int[] memoFrame = new int[MEMO];
    private static final float[][] memoKey = new float[MEMO][8];
    private static final float[][] memoRaw = new float[MEMO][];
    private static final float[] memoNow = new float[8];

    private static boolean memoable(Skel s) {
        return s.kind == 2 || s.kind == 4;
    }

    private static void memoKey(
            float[] key, Model model, float f, float g, float h, float i, float j, float k) {
        final HumanoidModel m = (HumanoidModel) model;
        key[0] = f;
        key[1] = g;
        key[2] = h;
        key[3] = i;
        key[4] = j;
        key[5] = k;
        key[6] = m.handSwingProgress;
        key[7] =
                (m.sneaking ? 1 : 0)
                        | (m.aimingBow ? 2 : 0)
                        | (m.hasVehicle ? 4 : 0)
                        | (m.isBaby ? 8 : 0)
                        | (m.leftHandItemId << 4)
                        | (m.rightHandItemId << 8);
    }

    private static boolean memoGet(
            Skel s,
            Model model,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float[] bo,
            int bat) {
        if (!memoable(s) || entity == null) {
            return false;
        }
        final int slot =
                (System.identityHashCode(model) * 31 + System.identityHashCode(entity))
                        & (MEMO - 1);
        if (memoModel[slot] != model
                || memoEntity[slot] != entity
                || memoFrame[slot] != Legion.frameNo()) {
            return false;
        }
        final float[] key = memoKey[slot];
        final float[] now = memoNow;
        memoKey(now, model, f, g, h, i, j, k);
        for (int q = 0; q < 8; q++) {
            if (Float.floatToIntBits(now[q]) != Float.floatToIntBits(key[q])) {
                return false;
            }
        }
        System.arraycopy(memoRaw[slot], 0, bo, bat, s.parts.length * 12);
        return true;
    }

    private static void memoPut(
            Skel s,
            Model model,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float[] bo,
            int bat) {
        if (!memoable(s) || entity == null) {
            return;
        }
        final int slot =
                (System.identityHashCode(model) * 31 + System.identityHashCode(entity))
                        & (MEMO - 1);
        memoModel[slot] = model;
        memoEntity[slot] = entity;
        memoFrame[slot] = Legion.frameNo();
        memoKey(memoKey[slot], model, f, g, h, i, j, k);
        final int len = s.parts.length * 12;
        if (memoRaw[slot] == null || memoRaw[slot].length < len) {
            memoRaw[slot] = new float[len];
        }
        System.arraycopy(bo, bat, memoRaw[slot], 0, len);
    }

    private static void maskHidden(Skel s, float[] bo, int bat) {
        for (int p = 0; p < s.parts.length; p++) {
            final ModelPart part = s.parts[p];
            if (part.invisible || !part.visible) {
                java.util.Arrays.fill(bo, bat + p * 12, bat + p * 12 + 12, 0.0F);
            }
        }
    }

    private static int poseTree(Skel s, float k, float[] bo, int bat) {
        final int count = s.parts.length;
        final float[] mat = s.mat;
        final boolean[] skip = new boolean[count];
        final boolean[] scl = new boolean[count];
        int out = 0;
        for (int p = 0; p < count; p++) {
            final ModelPart part = s.parts[p];
            final int par = s.parent[p];
            if (part.invisible || !part.visible || s.hide[p] || (par >= 0 && skip[par])) {
                skip[p] = true;
                if (bo != null) {
                    java.util.Arrays.fill(bo, bat + p * 12, bat + p * 12 + 12, 0.0F);
                }
                continue;
            }
            final float cx = (float) Math.cos(part.rotationX),
                    sx = (float) Math.sin(part.rotationX);
            final float cy = (float) Math.cos(part.rotationY),
                    sy = (float) Math.sin(part.rotationY);
            final float cz = (float) Math.cos(part.rotationZ),
                    sz = (float) Math.sin(part.rotationZ);
            final float l00, l01, l02, l10, l11, l12, l20, l21, l22;
            if (s.yxz != null && s.yxz[p]) {
                l00 = cy * cz + sy * sx * sz;
                l01 = -cy * sz + sy * sx * cz;
                l02 = sy * cx;
                l10 = cx * sz;
                l11 = cx * cz;
                l12 = -sx;
                l20 = -sy * cz + cy * sx * sz;
                l21 = sy * sz + cy * sx * cz;
                l22 = cy * cx;
            } else {
                l00 = cz * cy;
                l01 = cz * sy * sx - sz * cx;
                l02 = cz * sy * cx + sz * sx;
                l10 = sz * cy;
                l11 = sz * sy * sx + cz * cx;
                l12 = sz * sy * cx - cz * sx;
                l20 = -sy;
                l21 = cy * sx;
                l22 = cy * cx;
            }
            final float tx = part.pivotX * k + part.translateX;
            final float ty = part.pivotY * k + part.translateY + (par < 0 ? s.preY : 0.0F);
            final float tz = part.pivotZ * k + part.translateZ;
            final int o = p * 12;
            if (par < 0) {
                mat[o] = l00;
                mat[o + 1] = l01;
                mat[o + 2] = l02;
                mat[o + 3] = l10;
                mat[o + 4] = l11;
                mat[o + 5] = l12;
                mat[o + 6] = l20;
                mat[o + 7] = l21;
                mat[o + 8] = l22;
                mat[o + 9] = tx;
                mat[o + 10] = ty;
                mat[o + 11] = tz;
                final int gi = s.grp[p];
                if (gi >= 0) {
                    final float gx = s.gp[gi * 6], gy = s.gp[gi * 6 + 1], gz = s.gp[gi * 6 + 2];
                    for (int c = 0; c < 3; c++) {
                        mat[o + c] *= gx;
                        mat[o + 3 + c] *= gy;
                        mat[o + 6 + c] *= gz;
                    }
                    mat[o + 9] = gx * (s.gp[gi * 6 + 3] + tx);
                    mat[o + 10] = gy * (s.gp[gi * 6 + 4] + ty);
                    mat[o + 11] = gz * (s.gp[gi * 6 + 5] + tz);
                    scl[p] = gx != 1.0F || gy != 1.0F || gz != 1.0F;
                }
            } else {
                scl[p] = scl[par];
                final int q = par * 12;
                final float p00 = mat[q], p01 = mat[q + 1], p02 = mat[q + 2];
                final float p10 = mat[q + 3], p11 = mat[q + 4], p12 = mat[q + 5];
                final float p20 = mat[q + 6], p21 = mat[q + 7], p22 = mat[q + 8];
                mat[o] = p00 * l00 + p01 * l10 + p02 * l20;
                mat[o + 1] = p00 * l01 + p01 * l11 + p02 * l21;
                mat[o + 2] = p00 * l02 + p01 * l12 + p02 * l22;
                mat[o + 3] = p10 * l00 + p11 * l10 + p12 * l20;
                mat[o + 4] = p10 * l01 + p11 * l11 + p12 * l21;
                mat[o + 5] = p10 * l02 + p11 * l12 + p12 * l22;
                mat[o + 6] = p20 * l00 + p21 * l10 + p22 * l20;
                mat[o + 7] = p20 * l01 + p21 * l11 + p22 * l21;
                mat[o + 8] = p20 * l02 + p21 * l12 + p22 * l22;
                mat[o + 9] = p00 * tx + p01 * ty + p02 * tz + mat[q + 9];
                mat[o + 10] = p10 * tx + p11 * ty + p12 * tz + mat[q + 10];
                mat[o + 11] = p20 * tx + p21 * ty + p22 * tz + mat[q + 11];
            }
            final float m00 = mat[o], m01 = mat[o + 1], m02 = mat[o + 2];
            final float m10 = mat[o + 3], m11 = mat[o + 4], m12 = mat[o + 5];
            final float m20 = mat[o + 6], m21 = mat[o + 7], m22 = mat[o + 8];
            final float ax = mat[o + 9], ay = mat[o + 10], az = mat[o + 11];
            final float k00 = m00 * k,
                    k01 = m01 * k,
                    k02 = m02 * k,
                    k10 = m10 * k,
                    k11 = m11 * k,
                    k12 = m12 * k;
            final float k20 = m20 * k, k21 = m21 * k, k22 = m22 * k;
            if (bo != null) {
                final int q = bat + p * 12;
                bo[q] = k00;
                bo[q + 1] = k01;
                bo[q + 2] = k02;
                bo[q + 3] = ax;
                bo[q + 4] = k10;
                bo[q + 5] = k11;
                bo[q + 6] = k12;
                bo[q + 7] = ay;
                bo[q + 8] = k20;
                bo[q + 9] = k21;
                bo[q + 10] = k22;
                bo[q + 11] = az;
                continue;
            }
            final float[] a = s.verts[p];
            for (int at = 0; at < a.length; at += STRIDE) {
                final float x = a[at], y = a[at + 1], z = a[at + 2];
                work[out] = k00 * x + k01 * y + k02 * z + ax;
                work[out + 1] = k10 * x + k11 * y + k12 * z + ay;
                work[out + 2] = k20 * x + k21 * y + k22 * z + az;
                work[out + 3] = a[at + 3];
                work[out + 4] = a[at + 4];
                final float nx = a[at + 5], ny = a[at + 6], nz = a[at + 7];
                float tnx = m00 * nx + m01 * ny + m02 * nz;
                float tny = m10 * nx + m11 * ny + m12 * nz;
                float tnz = m20 * nx + m21 * ny + m22 * nz;
                if (scl[p]) {
                    final float inv =
                            1.0F / (float) Math.sqrt(tnx * tnx + tny * tny + tnz * tnz + 1.0e-12F);
                    tnx *= inv;
                    tny *= inv;
                    tnz *= inv;
                }
                work[out + 5] = tnx;
                work[out + 6] = tny;
                work[out + 7] = tnz;
                out += STRIDE;
            }
        }
        return bo != null ? count : out / STRIDE;
    }

    private static void group(
            Skel s, int g, float sx, float sy, float sz, float tx, float ty, float tz) {
        final int o = g * 6;
        s.gp[o] = sx;
        s.gp[o + 1] = sy;
        s.gp[o + 2] = sz;
        s.gp[o + 3] = tx;
        s.gp[o + 4] = ty;
        s.gp[o + 5] = tz;
    }

    private static void variant(Skel s, Model m, Entity e, float k) {
        final int n = s.parts.length;
        java.util.Arrays.fill(s.grp, -1);
        java.util.Arrays.fill(s.hide, false);
        switch (s.variantId) {
            case 1:
                {
                    if (!m.isBaby) {
                        break;
                    }
                    group(s, 0, 0.75F, 0.75F, 0.75F, 0.0F, 10.0F * k, 4.0F * k);
                    group(s, 1, 0.5F, 0.5F, 0.5F, 0.0F, 24.0F * k, 0.0F);
                    s.grp[s.idx[0]] = 0;
                    for (int i = 1; i < 8; i++) s.grp[s.idx[i]] = 1;
                    break;
                }
            case 2:
                {
                    if (!m.isBaby) {
                        break;
                    }
                    group(s, 0, 1.0F, 1.0F, 1.0F, 0.0F, 5.0F * k, 2.0F * k);
                    group(s, 1, 0.5F, 0.5F, 0.5F, 0.0F, 24.0F * k, 0.0F);
                    for (int i = 0; i < 12; i++) {
                        s.grp[s.idx[i]] = (i == 7 || i == 8 || i == 9 || i == 11) ? 0 : 1;
                    }
                    break;
                }
            case 3:
                {
                    if (!m.isBaby) {
                        break;
                    }
                    group(s, 0, 1.0F, 1.0F, 1.0F, 0.0F, 5.0F * k, 2.0F * k);
                    group(s, 1, 0.5F, 0.5F, 0.5F, 0.0F, 24.0F * k, 0.0F);
                    for (int i = 0; i < 8; i++) s.grp[s.idx[i]] = i == 0 ? 0 : 1;
                    break;
                }
            case 4:
                {
                    if (m.isBaby) {
                        group(s, 0, 0.75F, 0.75F, 0.75F, 0.0F, 16.0F * k, 0.0F);
                        group(s, 1, 0.5F, 0.5F, 0.5F, 0.0F, 24.0F * k, 0.0F);
                        s.grp[0] = 0;
                        for (int i = 1; i < n; i++) s.grp[i] = 1;
                    } else if (e.isSneaking()) {
                        group(s, 0, 1.0F, 1.0F, 1.0F, 0.0F, 0.2F, 0.0F);
                        for (int i = 0; i < n; i++) s.grp[i] = 0;
                    }
                    break;
                }
            case 5:
                horse(s, (net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity) e);
                break;
            default:
                break;
        }
    }

    private static void horse(
            Skel s, net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity h) {
        final int[] ix = s.idx;
        final int type = h.getType();
        final float grass = h.getGrassAnimationProgress(0.0F);
        final boolean adult = h.isNotBaby();
        final boolean saddle = adult && h.isSaddled();
        final boolean chest = adult && h.hasChest();
        final boolean mule = type == 1 || type == 2;
        final float n = h.getSize();
        final boolean rider = h.rider != null;
        java.util.Arrays.fill(s.hide, true);
        final int[] always = {
            0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 23, 37
        };
        for (int a : always) s.hide[ix[a]] = false;
        s.hide[ix[mule ? 21 : 19]] = false;
        s.hide[ix[mule ? 22 : 20]] = false;
        if (saddle) {
            for (int a = 26; a <= 34; a++) s.hide[ix[a]] = false;
            s.hide[ix[38]] = false;
            if (rider) {
                s.hide[ix[35]] = false;
                s.hide[ix[36]] = false;
            }
        }
        if (chest) {
            s.hide[ix[24]] = false;
            s.hide[ix[25]] = false;
        }
        if (!adult) {
            group(s, 0, n, 0.5F + n * 0.5F, n, 0.0F, 0.95F * (1.0F - n), 0.0F);
            group(s, 1, n, n, n, 0.0F, 1.35F * (1.0F - n), 0.0F);
            final float o = 0.5F + n * n * 0.5F;
            if (grass <= 0.0F) {
                group(s, 2, o, o, o, 0.0F, 1.35F * (1.0F - n), 0.0F);
            } else {
                group(
                        s,
                        2,
                        o,
                        o,
                        o,
                        0.0F,
                        0.9F * (1.0F - n) * grass + 1.35F * (1.0F - n) * (1.0F - grass),
                        0.15F * (1.0F - n) * grass);
            }
            for (int a = 4; a <= 15; a++) s.grp[ix[a]] = 0;
            final int[] bodyG = {0, 1, 2, 3, 23, 37};
            for (int a : bodyG) s.grp[ix[a]] = 1;
            s.grp[ix[16]] = 2;
            s.grp[ix[mule ? 21 : 19]] = 2;
            s.grp[ix[mule ? 22 : 20]] = 2;
        }
    }

    private static void humanoid(
            Skel s, Model model, Entity entity, float f, float g, float h, float i, float j) {
        final HumanoidModel m = (HumanoidModel) model;
        final ModelPart head = m.head,
                body = m.body,
                ra = m.rightArm,
                la = m.leftArm,
                rl = m.rightLeg,
                ll = m.leftLeg;
        head.rotationY = i / DEG;
        head.rotationX = j / DEG;
        ra.rotationX = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 2.0F * g * 0.5F;
        la.rotationX = MathHelper.cos(f * 0.6662F) * 2.0F * g * 0.5F;
        ra.rotationZ = 0.0F;
        la.rotationZ = 0.0F;
        rl.rotationX = MathHelper.cos(f * 0.6662F) * 1.4F * g;
        ll.rotationX = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
        rl.rotationY = 0.0F;
        ll.rotationY = 0.0F;
        if (m.hasVehicle) {
            ra.rotationX += (float) (-Math.PI / 5);
            la.rotationX += (float) (-Math.PI / 5);
            rl.rotationX = (float) (-Math.PI * 2.0 / 5.0);
            ll.rotationX = (float) (-Math.PI * 2.0 / 5.0);
            rl.rotationY = (float) (Math.PI / 10);
            ll.rotationY = (float) (-Math.PI / 10);
        }
        if (m.leftHandItemId != 0) {
            la.rotationX = la.rotationX * 0.5F - (float) (Math.PI / 10) * m.leftHandItemId;
        }
        ra.rotationY = 0.0F;
        ra.rotationZ = 0.0F;
        switch (m.rightHandItemId) {
            case 1:
                ra.rotationX = ra.rotationX * 0.5F - (float) (Math.PI / 10) * m.rightHandItemId;
                break;
            case 3:
                ra.rotationX = ra.rotationX * 0.5F - (float) (Math.PI / 10) * m.rightHandItemId;
                ra.rotationY = (float) (-Math.PI / 6);
                break;
            default:
                break;
        }
        la.rotationY = 0.0F;
        if (m.handSwingProgress > -9990.0F) {
            float l = m.handSwingProgress;
            body.rotationY = MathHelper.sin(MathHelper.sqrt(l) * (float) Math.PI * 2.0F) * 0.2F;
            ra.pivotZ = MathHelper.sin(body.rotationY) * 5.0F;
            ra.pivotX = -MathHelper.cos(body.rotationY) * 5.0F;
            la.pivotZ = -MathHelper.sin(body.rotationY) * 5.0F;
            la.pivotX = MathHelper.cos(body.rotationY) * 5.0F;
            ra.rotationY = ra.rotationY + body.rotationY;
            la.rotationY = la.rotationY + body.rotationY;
            la.rotationX = la.rotationX + body.rotationY;
            l = 1.0F - m.handSwingProgress;
            l *= l;
            l *= l;
            l = 1.0F - l;
            float sw = MathHelper.sin(l * (float) Math.PI);
            float n =
                    MathHelper.sin(m.handSwingProgress * (float) Math.PI)
                            * -(head.rotationX - 0.7F)
                            * 0.75F;
            ra.rotationX = (float) (ra.rotationX - (sw * 1.2 + n));
            ra.rotationY = ra.rotationY + body.rotationY * 2.0F;
            ra.rotationZ =
                    ra.rotationZ + MathHelper.sin(m.handSwingProgress * (float) Math.PI) * -0.4F;
        }
        if (m.sneaking) {
            body.rotationX = 0.5F;
            ra.rotationX += 0.4F;
            la.rotationX += 0.4F;
            rl.pivotZ = 4.0F;
            ll.pivotZ = 4.0F;
            rl.pivotY = 9.0F;
            ll.pivotY = 9.0F;
            head.pivotY = 1.0F;
        } else {
            body.rotationX = 0.0F;
            rl.pivotZ = 0.1F;
            ll.pivotZ = 0.1F;
            rl.pivotY = 12.0F;
            ll.pivotY = 12.0F;
            head.pivotY = 0.0F;
        }
        ra.rotationZ = ra.rotationZ + (MathHelper.cos(h * 0.09F) * 0.05F + 0.05F);
        la.rotationZ = la.rotationZ - (MathHelper.cos(h * 0.09F) * 0.05F + 0.05F);
        ra.rotationX = ra.rotationX + MathHelper.sin(h * 0.067F) * 0.05F;
        la.rotationX = la.rotationX - MathHelper.sin(h * 0.067F) * 0.05F;
        if (m.aimingBow) {
            final float l = 0.0F, mm = 0.0F;
            ra.rotationZ = 0.0F;
            la.rotationZ = 0.0F;
            ra.rotationY = -(0.1F - l * 0.6F) + head.rotationY;
            la.rotationY = 0.1F - l * 0.6F + head.rotationY + 0.4F;
            ra.rotationX = (float) (-Math.PI / 2) + head.rotationX;
            la.rotationX = (float) (-Math.PI / 2) + head.rotationX;
            ra.rotationX -= l * 1.2F - mm * 0.4F;
            la.rotationX -= l * 1.2F - mm * 0.4F;
            ra.rotationZ = ra.rotationZ + (MathHelper.cos(h * 0.09F) * 0.05F + 0.05F);
            la.rotationZ = la.rotationZ - (MathHelper.cos(h * 0.09F) * 0.05F + 0.05F);
            ra.rotationX = ra.rotationX + MathHelper.sin(h * 0.067F) * 0.05F;
            la.rotationX = la.rotationX - MathHelper.sin(h * 0.067F) * 0.05F;
        }
        copy(head, m.hat);
        if (s.kind == 3) {
            final PlayerModel pm = (PlayerModel) model;
            copy(ll, pm.leftPants);
            copy(rl, pm.rightPants);
            copy(la, pm.leftSleeve);
            copy(ra, pm.rightSleeve);
            copy(body, pm.jacket);
            ((PlayerCapeAccessor) (Object) pm).apex$cape().pivotY =
                    entity != null && entity.isSneaking() ? 2.0F : 0.0F;
        }
    }

    static boolean shadowPosable(Object model) {
        return model instanceof Model && SKELS.get(model) != null;
    }

    static boolean pureKind(Object model) {
        if (!(model instanceof Model)) {
            return false;
        }
        final Skel s = SKELS.get(model);
        return s != null && s.kind >= 0 && s.kind <= 3 && s.kind != 1;
    }

    private static int partIndex(Skel s, ModelPart p) {
        for (int i = 0; i < s.parts.length; i++) {
            if (s.parts[i] == p) {
                return i;
            }
        }
        return -1;
    }

    static int bonesPure(
            Object model,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float swing,
            int rightItem,
            boolean baby,
            boolean sneak,
            boolean ride,
            boolean aim,
            float[] bo,
            int bat) {
        if (!pureKind(model)) {
            return -1;
        }
        final Skel s = SKELS.get(model);
        final int count = s.parts.length;
        final float[] rx = new float[count], ry = new float[count], rz = new float[count];
        final float[] px = new float[count], py = new float[count], pz = new float[count];
        for (int p = 0; p < count; p++) {
            px[p] = s.parts[p].pivotX;
            py[p] = s.parts[p].pivotY;
            pz[p] = s.parts[p].pivotZ;
        }
        if (s.kind == 0) {
            rx[0] = j / DEG;
            ry[0] = i / DEG;
            rx[1] = (float) (Math.PI / 2);
            rx[2] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
            rx[3] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rx[4] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rx[5] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
        } else if (s.kind == 1) {
            for (int p = 0; p < 3; p++) {
                rx[p] = j / DEG;
                ry[p] = i / DEG;
            }
            rx[3] = (float) (Math.PI / 2);
            rx[4] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
            rx[5] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            rz[6] = h;
            rz[7] = -h;
        } else {
            final HumanoidModel m = (HumanoidModel) model;
            final int hd = partIndex(s, m.head),
                    bd = partIndex(s, m.body),
                    ra = partIndex(s, m.rightArm),
                    la = partIndex(s, m.leftArm),
                    rl = partIndex(s, m.rightLeg),
                    ll = partIndex(s, m.leftLeg);
            if (hd < 0 || bd < 0 || ra < 0 || la < 0 || rl < 0 || ll < 0) {
                return -1;
            }
            ry[hd] = i / DEG;
            rx[hd] = j / DEG;
            rx[ra] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 2.0F * g * 0.5F;
            rx[la] = MathHelper.cos(f * 0.6662F) * 2.0F * g * 0.5F;
            rx[rl] = MathHelper.cos(f * 0.6662F) * 1.4F * g;
            rx[ll] = MathHelper.cos(f * 0.6662F + (float) Math.PI) * 1.4F * g;
            if (ride) {
                rx[ra] += (float) (-Math.PI / 5);
                rx[la] += (float) (-Math.PI / 5);
                rx[rl] = (float) (-Math.PI * 2.0 / 5.0);
                rx[ll] = (float) (-Math.PI * 2.0 / 5.0);
                ry[rl] = (float) (Math.PI / 10);
                ry[ll] = (float) (-Math.PI / 10);
            }
            if (rightItem == 1 || rightItem == 3) {
                rx[ra] = rx[ra] * 0.5F - (float) (Math.PI / 10) * rightItem;
                if (rightItem == 3) {
                    ry[ra] = (float) (-Math.PI / 6);
                }
            }
            float l = swing;
            final float bodyY = MathHelper.sin(MathHelper.sqrt(l) * (float) Math.PI * 2.0F) * 0.2F;
            ry[bd] = bodyY;
            pz[ra] = MathHelper.sin(bodyY) * 5.0F;
            px[ra] = -MathHelper.cos(bodyY) * 5.0F;
            pz[la] = -MathHelper.sin(bodyY) * 5.0F;
            px[la] = MathHelper.cos(bodyY) * 5.0F;
            ry[ra] += bodyY;
            ry[la] += bodyY;
            rx[la] += bodyY;
            l = 1.0F - swing;
            l *= l;
            l *= l;
            l = 1.0F - l;
            final float sw = MathHelper.sin(l * (float) Math.PI);
            final float n = MathHelper.sin(swing * (float) Math.PI) * -(rx[hd] - 0.7F) * 0.75F;
            rx[ra] = (float) (rx[ra] - (sw * 1.2 + n));
            ry[ra] += bodyY * 2.0F;
            rz[ra] += MathHelper.sin(swing * (float) Math.PI) * -0.4F;
            if (sneak) {
                rx[bd] = 0.5F;
                rx[ra] += 0.4F;
                rx[la] += 0.4F;
                pz[rl] = 4.0F;
                pz[ll] = 4.0F;
                py[rl] = 9.0F;
                py[ll] = 9.0F;
                py[hd] = 1.0F;
            } else {
                rx[bd] = 0.0F;
                pz[rl] = 0.1F;
                pz[ll] = 0.1F;
                py[rl] = 12.0F;
                py[ll] = 12.0F;
                py[hd] = 0.0F;
            }
            rz[ra] += MathHelper.cos(h * 0.09F) * 0.05F + 0.05F;
            rz[la] -= MathHelper.cos(h * 0.09F) * 0.05F + 0.05F;
            rx[ra] += MathHelper.sin(h * 0.067F) * 0.05F;
            rx[la] -= MathHelper.sin(h * 0.067F) * 0.05F;
            if (aim) {
                rz[ra] = 0.0F;
                rz[la] = 0.0F;
                ry[ra] = -0.1F + ry[hd];
                ry[la] = 0.1F + ry[hd] + 0.4F;
                rx[ra] = (float) (-Math.PI / 2) + rx[hd];
                rx[la] = (float) (-Math.PI / 2) + rx[hd];
                rz[ra] += MathHelper.cos(h * 0.09F) * 0.05F + 0.05F;
                rz[la] -= MathHelper.cos(h * 0.09F) * 0.05F + 0.05F;
                rx[ra] += MathHelper.sin(h * 0.067F) * 0.05F;
                rx[la] -= MathHelper.sin(h * 0.067F) * 0.05F;
            }
            final int[][] copies;
            if (s.kind == 3) {
                final PlayerModel pm = (PlayerModel) model;
                copies =
                        new int[][] {
                            {hd, partIndex(s, m.hat)},
                            {ll, partIndex(s, pm.leftPants)},
                            {rl, partIndex(s, pm.rightPants)},
                            {la, partIndex(s, pm.leftSleeve)},
                            {ra, partIndex(s, pm.rightSleeve)},
                            {bd, partIndex(s, pm.jacket)}
                        };
            } else {
                copies = new int[][] {{hd, partIndex(s, m.hat)}};
            }
            for (int[] c : copies) {
                if (c[1] >= 0) {
                    rx[c[1]] = rx[c[0]];
                    ry[c[1]] = ry[c[0]];
                    rz[c[1]] = rz[c[0]];
                    px[c[1]] = px[c[0]];
                    py[c[1]] = py[c[0]];
                    pz[c[1]] = pz[c[0]];
                }
            }
        }
        final boolean sneakShift = !baby && s.kind >= 2 && s.kind <= 4 && sneak;
        final int firstBodyPart = s.headParts;
        for (int p = 0; p < count; p++) {
            final ModelPart part = s.parts[p];
            final float cx = (float) Math.cos(rx[p]), sx = (float) Math.sin(rx[p]);
            final float cy = (float) Math.cos(ry[p]), sy = (float) Math.sin(ry[p]);
            final float cz = (float) Math.cos(rz[p]), sz = (float) Math.sin(rz[p]);
            final float m00 = cz * cy, m01 = cz * sy * sx - sz * cx, m02 = cz * sy * cx + sz * sx;
            final float m10 = sz * cy, m11 = sz * sy * sx + cz * cx, m12 = sz * sy * cx - cz * sx;
            final float m20 = -sy, m21 = cy * sx, m22 = cy * cx;
            float sc = 1.0F,
                    ox0 = px[p] * k + part.translateX,
                    oy0 = py[p] * k + part.translateY + (sneakShift ? 0.2F : 0.0F),
                    oz0 = pz[p] * k + part.translateZ;
            if (baby) {
                if (p < firstBodyPart) {
                    sc = s.babyHeadScale;
                    oy0 += s.babyHeadY * k;
                    oz0 += s.babyHeadZ * k;
                } else {
                    sc = 0.5F;
                    oy0 += 24.0F * k;
                }
                ox0 *= sc;
                oy0 *= sc;
                oz0 *= sc;
            }
            final float q = sc * k;
            final int o = bat + p * 12;
            bo[o] = m00 * q;
            bo[o + 1] = m01 * q;
            bo[o + 2] = m02 * q;
            bo[o + 3] = ox0;
            bo[o + 4] = m10 * q;
            bo[o + 5] = m11 * q;
            bo[o + 6] = m12 * q;
            bo[o + 7] = oy0;
            bo[o + 8] = m20 * q;
            bo[o + 9] = m21 * q;
            bo[o + 10] = m22 * q;
            bo[o + 11] = oz0;
        }
        return count;
    }

    private static void copy(ModelPart from, ModelPart to) {
        to.rotationX = from.rotationX;
        to.rotationY = from.rotationY;
        to.rotationZ = from.rotationZ;
        to.pivotX = from.pivotX;
        to.pivotY = from.pivotY;
        to.pivotZ = from.pivotZ;
    }

    private static final IdentityHashMap<ModelPart, Skel> PART_SKELS = new IdentityHashMap<>();

    private static Skel partSkel(ModelPart root) {
        Skel s = PART_SKELS.get(root);
        if (s != null || PART_SKELS.containsKey(root)) {
            return s;
        }
        try {
            s = new Skel();
            s.kind = 10;
            final List<ModelPart> nodes = new ArrayList<>();
            final List<Integer> parents = new ArrayList<>();
            flatten(root, -1, nodes, parents);
            init(s, nodes, parents);
            s.idx = new int[0];
            if (!fill(s)) {
                s = null;
            }
        } catch (Throwable t) {
            s = null;
        }
        PART_SKELS.put(root, s);
        return s;
    }

    public static int partsOn;

    public static boolean partQueue(Object part, float scale) {
        return !failed
                && part instanceof ModelPart
                && Legion.tryQueue(part, null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, scale);
    }

    static float[][] legionMesh(Object self) {
        if (self instanceof ModelPart) {
            final Skel ps = partSkel((ModelPart) self);
            return ps != null && ps.parts.length <= 48 ? ps.verts : null;
        }
        final Model model = (Model) self;
        Skel s = SKELS.get(model);
        if (s == null) {
            if (SKELS.containsKey(model)) {
                return null;
            }
            s = build(model);
            SKELS.put(model, s);
        }
        return s != null && s.parts.length <= 48 ? s.verts : null;
    }

    static float posePt;

    static boolean hFree(Object model) {
        final Skel s = model instanceof Model ? SKELS.get(model) : null;
        if (s == null) {
            return false;
        }
        final Class<?> c = model.getClass();
        return s.kind == 0
                || s.kind == 10
                        && (c == CreeperModel.class
                                || c == SpiderModel.class
                                || c == VillagerModel.class);
    }

    private static boolean rePose;

    static int posable(Object model) {
        if (!(model instanceof Model)) {
            return 0;
        }
        final Skel s = SKELS.get(model);
        if (s == null) {
            return 0;
        }
        if (s.kind == 2 || s.kind == 3) {
            return 1;
        }
        final Class<?> c = model.getClass();
        if (s.kind == 0
                && (c == CowModel.class || c == PigModel.class || c == ChickenModel.class)) {
            return 2;
        }
        if (s.kind == 1
                || s.kind == 5
                || s.kind == 10
                        && (c == VillagerModel.class
                                || c == BlazeModel.class
                                || c == SilverfishModel.class
                                || c == EndermiteModel.class
                                || c == CreeperModel.class
                                || c == GhastModel.class
                                || c == RabbitModel.class
                                || c == SpiderModel.class
                                || c == WolfModel.class
                                || c == IronGolemModel.class
                                || c == OcelotModel.class
                                || c == WitchModel.class
                                || c == SquidModel.class
                                || c == BatModel.class
                                || c == SnowGolemModel.class
                                || c == HorseModel.class
                                || c == WitherModel.class
                                || c == GuardianModel.class
                                || c == SlimeModel.class)) {
            return 2;
        }
        if (s.kind == 4
                && (c == ZombieModel.class
                        || c == SkeletonModel.class
                        || c == EndermanModel.class)) {
            return 2;
        }
        return 0;
    }

    private static boolean[] keepVis = new boolean[64], keepInv = new boolean[64];

    static int bonesFor(
            Object model,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float swing,
            int rightItem,
            boolean baby,
            boolean sneak,
            boolean aim,
            float[] out,
            int at) {
        final Skel s = SKELS.get(model);
        if (s == null) {
            return 0;
        }
        synchronized (SKELS) {
            return bonesLocked(
                    s, model, entity, f, g, h, i, j, k, swing, rightItem, baby, sneak, aim, out,
                    at);
        }
    }

    private static int bonesLocked(
            Skel s,
            Object model,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float swing,
            int rightItem,
            boolean baby,
            boolean sneak,
            boolean aim,
            float[] out,
            int at) {
        final Model m = (Model) model;
        final float pSwing = m.handSwingProgress;
        final boolean pRide = m.hasVehicle, pBaby = m.isBaby;
        HumanoidModel hm = null;
        int pR = 0, pL = 0;
        boolean pSneak = false, pAim = false;
        if (model instanceof HumanoidModel) {
            hm = (HumanoidModel) model;
            pR = hm.rightHandItemId;
            pL = hm.leftHandItemId;
            pSneak = hm.sneaking;
            pAim = hm.aimingBow;
            hm.rightHandItemId = rightItem;
            hm.leftHandItemId = 0;
            hm.sneaking = sneak;
            hm.aimingBow = aim;
        }
        final WitchModel wm = model instanceof WitchModel ? (WitchModel) model : null;
        final boolean pHeld = wm != null && wm.heldItemId;
        if (wm != null) {
            wm.heldItemId = false;
        }
        final EndermanModel em = model instanceof EndermanModel ? (EndermanModel) model : null;
        final boolean pCarry = em != null && em.carryingBlock, pAngry = em != null && em.angry;
        if (em != null) {
            em.carryingBlock = false;
            em.angry = false;
        }
        final int np = s.parts.length;
        if (keepVis.length < np) {
            keepVis = new boolean[np * 2];
            keepInv = new boolean[np * 2];
        }
        final boolean[] vis = keepVis, inv = keepInv;
        for (int p = 0; p < np; p++) {
            vis[p] = s.parts[p].visible;
            inv[p] = s.parts[p].invisible;
            s.parts[p].visible = true;
            s.parts[p].invisible = false;
        }
        m.handSwingProgress = swing;
        m.hasVehicle = false;
        m.isBaby = baby;
        rePose = true;
        try {
            return pose(s, m, entity, f, g, h, i, j, k, out, at);
        } catch (Throwable t) {
            return 0;
        } finally {
            rePose = false;
            for (int p = 0; p < np; p++) {
                s.parts[p].visible = vis[p];
                s.parts[p].invisible = inv[p];
            }
            m.handSwingProgress = pSwing;
            m.hasVehicle = pRide;
            m.isBaby = pBaby;
            if (wm != null) {
                wm.heldItemId = pHeld;
            }
            if (em != null) {
                em.carryingBlock = pCarry;
                em.angry = pAngry;
            }
            if (hm != null) {
                hm.rightHandItemId = pR;
                hm.leftHandItemId = pL;
                hm.sneaking = pSneak;
                hm.aimingBow = pAim;
            }
        }
    }

    static int bones(
            Object self,
            Entity entity,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float[] out,
            int at) {
        if (self instanceof ModelPart) {
            final Skel ps = partSkel((ModelPart) self);
            return ps == null ? 0 : poseTree(ps, k, out, at);
        }
        final Model model = (Model) self;
        final Skel s = SKELS.get(model);
        if (s == null) {
            return 0;
        }
        return pose(s, model, entity, f, g, h, i, j, k, out, at);
    }

    private static long stateChecked;
    private static boolean stateDirty = true;
    private static int prevBuffer, prevClient = 33984;

    private static java.nio.ByteBuffer vbuf =
            java.nio.ByteBuffer.allocateDirect(4096 * STRIDE * 4)
                    .order(java.nio.ByteOrder.nativeOrder());
    private static FloatBuffer vfloats = vbuf.asFloatBuffer();

    private static void draw(int vertices) {
        {
            final int bytes = vertices * STRIDE * 4;
            if (vbuf.capacity() < bytes) {
                vbuf =
                        java.nio.ByteBuffer.allocateDirect(bytes * 2)
                                .order(java.nio.ByteOrder.nativeOrder());
                vfloats = vbuf.asFloatBuffer();
            }
            vfloats.clear();
            vfloats.put(work, 0, vertices * STRIDE);
            vbuf.clear();
            final int first = ImmediateVao.begin(ImmediateVao.MODEL, vbuf, vertices, STRIDE * 4);
            if (first >= 0) {
                try {
                    GL11.glDrawArrays(GL11.GL_QUADS, first, vertices);
                } finally {
                    ImmediateVao.end();
                    vbuf.clear();
                }
                return;
            }
        }
        if (buf.capacity() < vertices * STRIDE) {
            buf = BufferUtils.createFloatBuffer(vertices * STRIDE);
        }
        buf.clear();
        buf.put(work, 0, vertices * STRIDE);

        final long now = System.nanoTime();
        if (stateDirty || now - stateChecked > 25_000_000L) {
            prevBuffer = Bindings.arrayBuffer();
            prevClient = Bindings.clientTexture();
            stateChecked = now;
            stateDirty = prevBuffer != 0 || prevClient != 33984;
        }
        if (prevBuffer != 0) {
            GL15.glBindBuffer(34962, 0);
        }
        if (prevClient != 33984) {
            GL13.glClientActiveTexture(33984);
        }
        final int bytes = STRIDE * 4;
        buf.position(0);
        GL11.glVertexPointer(3, bytes, buf);
        buf.position(3);
        GL11.glTexCoordPointer(2, bytes, buf);
        buf.position(5);
        GL11.glNormalPointer(bytes, buf);
        GL11.glEnableClientState(32884);
        GL11.glEnableClientState(32888);
        GL11.glEnableClientState(32885);
        GL11.glDrawArrays(GL11.GL_QUADS, 0, vertices);
        GL11.glDisableClientState(32885);
        GL11.glDisableClientState(32888);
        GL11.glDisableClientState(32884);
        if (prevClient != 33984) {
            GL13.glClientActiveTexture(prevClient);
        }
        if (prevBuffer != 0) {
            GL15.glBindBuffer(34962, prevBuffer);
        }
    }
}
