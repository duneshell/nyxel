package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.ChickenModel;
import net.minecraft.client.render.model.entity.CowModel;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PigModel;
import net.minecraft.client.render.model.entity.QuadrupedModel;
import net.minecraft.client.render.model.entity.SkeletonModel;
import net.minecraft.client.render.model.entity.ZombieModel;
import net.minecraft.client.render.model.entity.ZombieVillagerModel;

/**
 * Vanilla oracle (FIX P1.24, non-humanoid kinds): the bone matrices Tableau replays for pig, cow,
 * chicken, zombie, zombie villager and skeleton against vanilla's own {@code setAngles} plus
 * vanilla's baby transforms (read from the decompiled {@code render} methods). Not covered: sheep
 * (its pose needs the entity), creeper, spider and the other tree models, and the sneak shift of
 * zombie/skeleton (it reads the entity). Tries: {@code -Doracle.tries=N}.
 */
class PoseKindsOracleTest {
    private static final float K = 0.0625F;
    private static Model[] models;

    private static synchronized Model[] models() {
        if (models == null) {
            Bootstrap.init();
            models =
                    new Model[] {
                        new PigModel(),
                        new CowModel(),
                        new ChickenModel(),
                        new ZombieModel(),
                        new ZombieVillagerModel(),
                        new SkeletonModel()
                    };
            for (Model m : models) {
                assertTrue(EntityEngine.plant(m), m.getClass().getSimpleName());
            }
        }
        return models;
    }

    @Property
    void bonesEqualVanilla(
            @ForAll @IntRange(min = 0, max = 5) int kind,
            @ForAll @FloatRange(min = -50F, max = 50F) float f,
            @ForAll @FloatRange(min = 0F, max = 1F) float g,
            @ForAll @FloatRange(min = 0F, max = 500F) float h,
            @ForAll @FloatRange(min = -180F, max = 180F) float i,
            @ForAll @FloatRange(min = -90F, max = 90F) float j,
            @ForAll @FloatRange(min = 0F, max = 1F) float swing,
            @ForAll boolean baby,
            @ForAll boolean sneak,
            @ForAll boolean aim) {
        check(kind, f, g, h, i, j, swing, baby, sneak, aim);
    }

    @Example
    void everyKindAdultAndBaby() {
        for (int kind = 0; kind < 6; kind++) {
            check(kind, 3.1F, 0.7F, 40F, 25F, -20F, 0.4F, false, false, false);
            check(kind, 3.1F, 0.7F, 40F, 25F, -20F, 0.4F, true, false, false);
        }
    }

    private static void check(
            int kind,
            float f,
            float g,
            float h,
            float i,
            float j,
            float swing,
            boolean baby,
            boolean sneak,
            boolean aim) {
        final Model m = models()[kind];
        final ModelPart[] parts;
        final int headParts;
        final float babyY, babyZ, babyScale;
        final boolean pure;
        if (m instanceof QuadrupedModel) {
            final QuadrupedModel q = (QuadrupedModel) m;
            parts =
                    new ModelPart[] {
                        q.head,
                        q.body,
                        q.backRightLeg,
                        q.backLeftLeg,
                        q.frontRightLeg,
                        q.frontLeftLeg
                    };
            headParts = 1;
            babyY = field(q, "babyHeadHeightOffset");
            babyZ = field(q, "babyHeadOffset");
            babyScale = 1.0F;
            pure = true;
        } else if (m instanceof ChickenModel) {
            final ChickenModel c = (ChickenModel) m;
            parts =
                    new ModelPart[] {
                        c.head,
                        c.beak,
                        c.waddle,
                        c.body,
                        c.rightLeg,
                        c.leftLeg,
                        c.rightWing,
                        c.leftWing
                    };
            headParts = 3;
            babyY = 5.0F;
            babyZ = 2.0F;
            babyScale = 1.0F;
            pure = false;
        } else {
            final HumanoidModel q = (HumanoidModel) m;
            parts =
                    new ModelPart[] {
                        q.head, q.body, q.rightArm, q.leftArm, q.rightLeg, q.leftLeg, q.hat
                    };
            headParts = 1;
            babyY = 16.0F;
            babyZ = 0.0F;
            babyScale = 0.75F;
            pure = false;
        }
        final float[] bo = new float[12 * parts.length];
        final int got =
                pure
                        ? EntityEngine.bonesPure(
                                m, f, g, h, i, j, K, swing, 0, baby, sneak, false, aim, bo, 0)
                        : EntityEngine.bonesFor(
                                m, null, f, g, h, i, j, K, swing, 0, baby, sneak, aim, bo, 0);
        assertEquals(parts.length, got, m.getClass().getSimpleName());
        m.isBaby = baby;
        m.hasVehicle = false;
        m.handSwingProgress = swing;
        if (m instanceof HumanoidModel) {
            final HumanoidModel hm = (HumanoidModel) m;
            hm.sneaking = sneak;
            hm.aimingBow = aim;
            hm.rightHandItemId = 0;
            hm.leftHandItemId = 0;
        }
        m.setAngles(f, g, h, i, j, K, null);
        for (int p = 0; p < parts.length; p++) {
            final float[] want = OracleSupport.reference(parts[p], K, false);
            final float s = baby ? (p < headParts ? babyScale : 0.5F) : 1.0F;
            for (int e = 0; e < 12; e++) {
                float w = want[e];
                if (baby) {
                    if (e == 7) {
                        w += p < headParts ? babyY * K : 24.0F * K;
                    } else if (e == 11 && p < headParts) {
                        w += babyZ * K;
                    } else if (e == 11) {
                        w += 0.0F;
                    }
                    w *= e % 4 == 3 ? s : s;
                }
                final float have = bo[p * 12 + e];
                final String where =
                        m.getClass().getSimpleName()
                                + " baby="
                                + baby
                                + " part "
                                + p
                                + " element "
                                + e;
                if (e % 4 == 3) {
                    assertEquals(w, have, where + " translation");
                } else {
                    assertTrue(
                            Math.abs(w - have) <= OracleSupport.MAX_ABS,
                            where + ": " + w + " vs " + have);
                }
            }
        }
    }

    private static float field(Object o, String name) {
        try {
            final java.lang.reflect.Field f = QuadrupedModel.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.getFloat(o);
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }
}
