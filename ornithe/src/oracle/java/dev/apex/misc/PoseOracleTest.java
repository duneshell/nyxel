package dev.apex.misc;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.entity.HumanoidModel;

/**
 * Vanilla oracle (FIX P1.24): Nyxel's humanoid bone matrices ({@code EntityEngine.bonesPure}, what
 * Tableau/Legion replay) against vanilla's own {@code HumanoidModel.setAngles}, run on the same
 * random entity state. Tries: {@code -Doracle.tries=N} (default 10000).
 */
class PoseOracleTest {
    @Property
    void humanoidBonesEqualVanilla(
            @ForAll @FloatRange(min = -50F, max = 50F) float f,
            @ForAll @FloatRange(min = 0F, max = 1F) float g,
            @ForAll @FloatRange(min = 0F, max = 500F) float h,
            @ForAll @FloatRange(min = -180F, max = 180F) float i,
            @ForAll @FloatRange(min = -90F, max = 90F) float j,
            @ForAll @FloatRange(min = 0F, max = 1F) float swing,
            @ForAll @IntRange(min = 0, max = 3) int item,
            @ForAll boolean sneak,
            @ForAll boolean ride,
            @ForAll boolean aim)
            throws ReflectiveOperationException {
        check(f, g, h, i, j, swing, item, sneak, ride, aim);
    }

    /**
     * The jqwik counterexample of the CI failure: head pitch -29.68 with sneak, ride and aim. It
     * failed by 2.4e-8 until the engine used vanilla's 57.295776f.
     */
    @Example
    void pinnedCounterexample() throws ReflectiveOperationException {
        check(0F, 0F, 6.6F, 0F, -29.68F, 0F, 0, true, true, true);
    }

    private static void check(
            float f,
            float g,
            float h,
            float i,
            float j,
            float swing,
            int item,
            boolean sneak,
            boolean ride,
            boolean aim)
            throws ReflectiveOperationException {
        Bootstrap.init();
        final float k = 0.0625F;
        final HumanoidModel m = OracleSupport.model();
        final float[] bo = new float[12 * 7];
        org.junit.jupiter.api.Assertions.assertEquals(
                7,
                EntityEngine.bonesPure(
                        m, f, g, h, i, j, k, swing, item, false, sneak, ride, aim, bo, 0));
        OracleSupport.vanilla(m, f, g, h, i, j, k, swing, item, sneak, ride, aim);
        OracleSupport.compare(m, bo, k, sneak, "");
    }
}
