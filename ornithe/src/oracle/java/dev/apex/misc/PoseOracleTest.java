package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Assertions;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * Vanilla oracle (FIX P1.24): Nyxel's humanoid bone matrices ({@code EntityEngine.bonesPure}, what Tableau/Legion replay) against
 * vanilla's own {@code HumanoidModel.setAngles}, run on the same random entity state. Vanilla loaded headless from the game jar.
 * The reference matrix of a part is what vanilla's {@code ModelPart.render} builds on the matrix stack (translate to the pivot,
 * rotate Z, Y, X) in double precision, rounded once to float; translations are compared exactly, rotation elements to MAX_ABS.
 */
class PoseOracleTest {
    /**
     * The rotation part is trigonometry: vanilla leaves it to the GL driver (glRotatef in float), Nyxel computes it in float from the
     * same angles, the reference here in double. Bit-equal is not reachable between those: with -Doracle.abs=0 the smallest failing case is all
     * inputs 0 with sneak, ride and aim set, 1 ulp (0.06187708 vs 0.061877083). Rotation elements are compared to 2e-8 absolute (the
     * elements are scaled by 1/16, a float step there is 4e-9 to 7e-9; near cancellation a few dozen ulps are still that small).
     * Translations are exact.
     */
    private static final float MAX_ABS = Float.parseFloat(System.getProperty("oracle.abs", "2e-8"));

    private static HumanoidModel shared;

    /** One model for the whole run: EntityEngine keeps every model it is given in a static map. */
    private static synchronized HumanoidModel model() throws ReflectiveOperationException {
        if (shared == null) {
            shared = create();
        }
        return shared;
    }

    private static HumanoidModel create() throws ReflectiveOperationException {
        final Class<?> skelClass = Class.forName("dev.apex.misc.EntityEngine$Skel");
        final Constructor<?> c = skelClass.getDeclaredConstructor();
        c.setAccessible(true);
        final Object skel = c.newInstance();
        final HumanoidModel m = new HumanoidModel(0.0F);
        set(skelClass, skel, "kind", 2);
        set(skelClass, skel, "parts", new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat});
        set(skelClass, skel, "headParts", 1);
        final Field f = EntityEngine.class.getDeclaredField("SKELS");
        f.setAccessible(true);
        final java.util.Map map = (java.util.Map) f.get(null);
        map.put(m, skel);
        return m;
    }

    private static void set(Class<?> c, Object o, String name, Object v) throws ReflectiveOperationException {
        final Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    @Property(tries = 100000)
    void humanoidBonesEqualVanilla(@ForAll @FloatRange(min = -50F, max = 50F) float f, @ForAll @FloatRange(min = 0F, max = 1F) float g,
                                   @ForAll @FloatRange(min = 0F, max = 500F) float h, @ForAll @FloatRange(min = -180F, max = 180F) float i,
                                   @ForAll @FloatRange(min = -90F, max = 90F) float j, @ForAll @FloatRange(min = 0F, max = 1F) float swing,
                                   @ForAll @IntRange(min = 0, max = 3) int item, @ForAll boolean sneak, @ForAll boolean ride, @ForAll boolean aim)
            throws ReflectiveOperationException {
        check(f, g, h, i, j, swing, item, sneak, ride, aim);
    }

    /** The jqwik counterexample of the CI failure (seed from a 100000-try run): head pitch -29.68 with sneak, ride and aim. It failed by 2.4e-8 until the engine used vanilla's 57.295776f. */
    @net.jqwik.api.Example
    void pinnedCounterexample() throws ReflectiveOperationException {
        check(0F, 0F, 6.6F, 0F, -29.68F, 0F, 0, true, true, true);
    }

    private static void check(float f, float g, float h, float i, float j, float swing, int item, boolean sneak, boolean ride, boolean aim)
            throws ReflectiveOperationException {
        Bootstrap.init();
        final float k = 0.0625F;
        final HumanoidModel m = model();
        final float[] bo = new float[12 * 7];
        assertEquals(7, EntityEngine.bonesPure(m, f, g, h, i, j, k, swing, item, false, sneak, ride, aim, bo, 0));

        m.sneaking = sneak;
        m.aimingBow = aim;
        m.hasVehicle = ride;
        m.rightHandItemId = item;
        m.leftHandItemId = 0;
        m.handSwingProgress = swing;
        m.setAngles(f, g, h, i, j, k, null);
        final ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat};
        for (int p = 0; p < parts.length; p++) {
            final float[] want = reference(parts[p], k, sneak);
            for (int e = 0; e < 12; e++) {
                final float got = bo[p * 12 + e];
                if (e % 4 == 3) {
                    assertEquals(want[e], got, "translation: part " + p + " element " + e);
                } else {
                    Assertions.assertTrue(Math.abs(want[e] - got) <= MAX_ABS,
                            "rotation: part " + p + " element " + e + ": " + want[e] + " vs " + got);
                }
            }
        }
    }

    /** Row-major 3x4: R * k, then the translation. */
    private static float[] reference(ModelPart p, float k, boolean sneak) {
        final double cx = Math.cos(p.rotationX), sx = Math.sin(p.rotationX), cy = Math.cos(p.rotationY), sy = Math.sin(p.rotationY),
                cz = Math.cos(p.rotationZ), sz = Math.sin(p.rotationZ);
        final double[] r = {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx, 0,
                sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx, 0,
                -sy, cy * sx, cy * cx, 0};
        r[3] = (double) p.pivotX * k + p.translateX;
        r[7] = (double) p.pivotY * k + p.translateY + (sneak ? 0.2 : 0.0);
        r[11] = (double) p.pivotZ * k + p.translateZ;
        final float[] out = new float[12];
        for (int e = 0; e < 12; e++) {
            out[e] = (float) (e % 4 == 3 ? r[e] : r[e] * k);
        }
        return out;
    }
}
