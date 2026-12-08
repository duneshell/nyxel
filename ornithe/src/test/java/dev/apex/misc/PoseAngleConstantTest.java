package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import net.jqwik.api.Example;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;

/**
 * FIX P1.24: head angles are degrees divided by vanilla's float constant 57.295776f, not by the
 * nearest float to 180/pi.
 */
class PoseAngleConstantTest {
    @Example
    void headPitchUsesVanillasConstant() throws ReflectiveOperationException {
        Bootstrap.init();
        final Class<?> skelClass = Class.forName("dev.apex.misc.EntityEngine$Skel");
        final java.lang.reflect.Constructor<?> c = skelClass.getDeclaredConstructor();
        c.setAccessible(true);
        final Object skel = c.newInstance();
        final HumanoidModel m = new HumanoidModel(0.0F);
        field(skelClass, "kind").set(skel, 2);
        field(skelClass, "parts")
                .set(
                        skel,
                        new ModelPart[] {
                            m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat
                        });
        field(skelClass, "headParts").set(skel, 1);
        ((java.util.Map) field(EntityEngine.class, "SKELS").get(null)).put(m, skel);
        final float k = 0.0625F;
        final float[] bo = new float[84];
        int checked = 0;
        for (int d = -9000; d <= 9000; d += 7) {
            final float j = d / 100.0F;
            assertEquals(
                    7,
                    EntityEngine.bonesPure(
                            m, 0F, 0F, 0F, 0F, j, k, 0F, 0, false, false, false, false, bo, 0));
            m.setAngles(0F, 0F, 0F, 0F, j, k, null);
            assertEquals((float) (Math.sin(m.head.rotationX) * k), bo[9], "pitch " + j);
            checked++;
        }
        assertEquals(2572, checked);
    }

    private static Field field(Class<?> c, String name) throws ReflectiveOperationException {
        final Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
}
