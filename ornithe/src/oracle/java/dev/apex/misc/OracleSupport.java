package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import org.junit.jupiter.api.Assertions;

/**
 * Shared by the oracle tests: the vanilla humanoid model planted in {@code EntityEngine} (which
 * needs mixin accessors to build its own), vanilla's pose for a state, and the comparison. Rotation
 * elements are trigonometry that vanilla leaves to the GL driver's {@code glRotatef}; bit-equal is
 * not reachable, they are compared to {@link #MAX_ABS} (never raised), translations exactly.
 */
final class OracleSupport {
    private OracleSupport() {}

    static final float MAX_ABS = Float.parseFloat(System.getProperty("oracle.abs", "2e-8"));

    static HumanoidModel shared;

    /** One model for the whole run: EntityEngine keeps every model it is given in a static map. */
    static synchronized HumanoidModel model() throws ReflectiveOperationException {
        if (shared == null) {
            shared = create();
        }
        return shared;
    }

    static HumanoidModel create() throws ReflectiveOperationException {
        final Class<?> skelClass = Class.forName("dev.apex.misc.EntityEngine$Skel");
        final Constructor<?> c = skelClass.getDeclaredConstructor();
        c.setAccessible(true);
        final Object skel = c.newInstance();
        final HumanoidModel m = new HumanoidModel(0.0F);
        set(skelClass, skel, "kind", 2);
        set(
                skelClass,
                skel,
                "parts",
                new ModelPart[] {
                    m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat
                });
        set(skelClass, skel, "headParts", 1);
        final Field f = EntityEngine.class.getDeclaredField("SKELS");
        f.setAccessible(true);
        final java.util.Map map = (java.util.Map) f.get(null);
        map.put(m, skel);
        return m;
    }

    static void set(Class<?> c, Object o, String name, Object v)
            throws ReflectiveOperationException {
        final Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    /** Sets the vanilla model's flags and runs vanilla's {@code HumanoidModel.setAngles}. */
    static void vanilla(
            HumanoidModel m,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float swing,
            int item,
            boolean sneak,
            boolean ride,
            boolean aim) {
        m.sneaking = sneak;
        m.aimingBow = aim;
        m.hasVehicle = ride;
        m.rightHandItemId = item;
        m.leftHandItemId = 0;
        m.handSwingProgress = swing;
        m.setAngles(f, g, h, i, j, k, null);
    }

    /** Compares the 7 bone matrices {@code bo} with the vanilla model's current pose. */
    static void compare(HumanoidModel m, float[] bo, float k, boolean sneak, String where) {
        final ModelPart[] parts = {
            m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat
        };
        for (int p = 0; p < parts.length; p++) {
            final float[] want = reference(parts[p], k, sneak);
            for (int e = 0; e < 12; e++) {
                final float got = bo[p * 12 + e];
                if (e % 4 == 3) {
                    assertEquals(want[e], got, where + " translation: part " + p + " element " + e);
                } else {
                    Assertions.assertTrue(
                            Math.abs(want[e] - got) <= MAX_ABS,
                            where
                                    + " rotation: part "
                                    + p
                                    + " element "
                                    + e
                                    + ": "
                                    + want[e]
                                    + " vs "
                                    + got);
                }
            }
        }
    }

    /** Row-major 3x4: R * k, then the translation. */
    static float[] reference(ModelPart p, float k, boolean sneak) {
        final double cx = Math.cos(p.rotationX),
                sx = Math.sin(p.rotationX),
                cy = Math.cos(p.rotationY),
                sy = Math.sin(p.rotationY),
                cz = Math.cos(p.rotationZ),
                sz = Math.sin(p.rotationZ);
        final double[] r = {
            cz * cy,
            cz * sy * sx - sz * cx,
            cz * sy * cx + sz * sx,
            0,
            sz * cy,
            sz * sy * sx + cz * cx,
            sz * sy * cx - cz * sx,
            0,
            -sy,
            cy * sx,
            cy * cx,
            0
        };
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
