package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.entity.HumanoidModel;

/**
 * Why {@code Tableau} must not replay a record that has no pose (FIX P1.24): an entity that stands
 * perfectly still still changes in vanilla every frame, because the arms sway with its age. The
 * still record is the capture frame's matrices; this compares them with vanilla's pose at later
 * ages and finds the smallest age step at which they differ by more than the tolerance.
 */
class StillRecordOracleTest {
    @Example
    void aStillRecordDivergesWithinOneTick() throws ReflectiveOperationException {
        Bootstrap.init();
        final HumanoidModel m = OracleSupport.model();
        final float k = 0.0625F;
        final float[] captured = new float[84];
        EntityEngine.bonesPure(
                m, 0F, 0F, 100F, 0F, 0F, k, 0F, 0, false, false, false, false, captured, 0);
        float worst = 0F;
        for (int n = 1; n <= 20; n++) {
            final float[] now = new float[84];
            EntityEngine.bonesPure(
                    m,
                    0F,
                    0F,
                    100F + n * 0.05F,
                    0F,
                    0F,
                    k,
                    0F,
                    0,
                    false,
                    false,
                    false,
                    false,
                    now,
                    0);
            for (int e = 0; e < 84; e++) {
                worst = Math.max(worst, Math.abs(now[e] - captured[e]));
            }
        }
        // one full second of 20 frames at 0.05 ticks apart is one tick of age: the still record is
        // off by more than the tolerance
        assertTrue(worst > OracleSupport.MAX_ABS, "worst difference " + worst);
        assertFalse(Tableau.stillRecordExact());
    }
}
