package dev.apex.misc;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.minecraft.Bootstrap;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.entity.living.mob.hostile.ZombieEntity;

/**
 * Vanilla oracle (FIX P1.24, replay half). A record captured on one frame is re-posed on later
 * frames from {@code Tableau.livingPose} ({@code Legion.Pose}: limb phase relative to the capture,
 * swing amount, age, head angles, swing, flags) and {@code EntityEngine.bonesPure}, exactly as
 * {@code Legion.poseInto} calls it. This drives one zombie through a random walk (head turns, body
 * turns, walking and stopping, attack swings, sneak toggles, frames that skip ticks or fall between
 * ticks), captures on the first frame, replays on every later frame, and compares each frame's bone
 * matrices with vanilla's {@code HumanoidModel.setAngles} fed the arguments vanilla's {@code
 * LivingEntityRenderer} computes for that frame from the entity's real state. Tolerance as in
 * {@link PoseOracleTest}.
 *
 * <p>Not covered: the captured vertex data and its lifetime (8-12 s, {@code Tableau.lgUntil}) and
 * the look hash that invalidates it, the GPU shader pose, the body-yaw turn of the whole model,
 * hurt colour, and the capture-time decision {@code checkPose} takes from the captured draw
 * arguments (here the captured arguments are vanilla's own, so it always accepts).
 */
class TableauReplayOracleTest {
    /**
     * One frame of the walk: ticks since the last frame, partial tick, and what changes in each
     * tick.
     */
    record Step(
            int ticks,
            float pt,
            float body,
            float head,
            float pitch,
            float walk,
            boolean swing,
            boolean sneak) {}

    @Provide
    Arbitrary<List<Step>> walks() {
        final Arbitrary<Step> step =
                net.jqwik.api.Combinators.combine(
                                Arbitraries.frequencyOf(
                                                net.jqwik.api.Tuple.of(
                                                        20, Arbitraries.integers().between(0, 3)),
                                                net.jqwik.api.Tuple.of(
                                                        1, Arbitraries.integers().between(4, 300))),
                                        Arbitraries.floats().between(0F, 0.999F).ofScale(3),
                                Arbitraries.floats().between(-40F, 40F),
                                        Arbitraries.floats().between(-60F, 60F),
                                Arbitraries.floats().between(-8F, 8F),
                                        Arbitraries.floats().between(0F, 1F),
                                Arbitraries.of(true, false, false, false),
                                        Arbitraries.of(true, false, false, false))
                        .as(Step::new);
        return step.list().ofMinSize(2).ofMaxSize(40);
    }

    @Property
    void replayMatchesVanillaEveryFrame(@ForAll("walks") List<Step> walk)
            throws ReflectiveOperationException {
        run(walk);
    }

    private static void run(List<Step> walk) throws ReflectiveOperationException {
        Bootstrap.init();
        final HumanoidModel m = OracleSupport.model();
        final ZombieEntity e = new ZombieEntity(null);
        final Class<?> recClass = Class.forName("dev.apex.misc.Tableau$Rec");
        final Constructor<?> rc = recClass.getDeclaredConstructor();
        rc.setAccessible(true);
        final Object rec = rc.newInstance();
        final Method livingPose =
                Tableau.class.getDeclaredMethod(
                        "livingPose",
                        net.minecraft.entity.living.LivingEntity.class,
                        recClass,
                        float.class,
                        int.class,
                        float.class,
                        float.class);
        livingPose.setAccessible(true);
        final Method walkOk = Tableau.class.getDeclaredMethod("walkOk", recClass, float[].class);
        walkOk.setAccessible(true);
        final float k = 0.0625F;
        boolean captured = false;
        float walkTarget = 0F;
        for (int n = 0; n < walk.size(); n++) {
            final Step s = walk.get(n);
            for (int t = 0; t < s.ticks(); t++) {
                tick(e, s, walkTarget);
            }
            walkTarget = s.walk();
            final float pt = s.pt();
            final float[] v = vanillaArgs(e, pt);
            final boolean sneak = s.sneak();
            final float swing = swingProgress(e, pt);
            final Legion.Pose p = (Legion.Pose) livingPose.invoke(null, e, rec, pt, 0, swing, 1.0F);
            if (!captured) {
                // the capture frame: the draw arguments are vanilla's own; accept as checkPose does
                walkOk.invoke(null, rec, new float[] {v[0], v[1], v[2], v[3], v[4], k});
                final Class<?> rc2 = rec.getClass();
                set(rc2, rec, "capB", get(rc2, rec, "expB"));
                set(rc2, rec, "capX", get(rc2, rec, "expX"));
                set(rc2, rec, "capY", get(rc2, rec, "expY"));
                set(rc2, rec, "capF", v[0]);
                set(
                        rc2,
                        rec,
                        "limb",
                        (double)
                                (v[0] / 1.0F
                                        + ((boolean) get(rc2, rec, "posZero")
                                                ? 0.0F
                                                : (float) get(rc2, rec, "expAmt")
                                                        * (1.0F
                                                                - (float)
                                                                        get(rc2, rec, "expPt")))));
                set(rc2, rec, "lastTime", get(rc2, rec, "expTime"));
                set(rc2, rec, "posedReady", true);
                captured = true;
                continue; // the capture frame itself is vanilla's own draw
            }
            final float[] bo = new float[84];
            final float capF = (float) get(rec.getClass(), rec, "capF");
            final float[] cap = {capF};
            // exactly as Legion.poseInto: captured f + df
            org.junit.jupiter.api.Assertions.assertEquals(
                    7,
                    EntityEngine.bonesPure(
                            m,
                            cap[0] + p.df,
                            p.g,
                            p.h,
                            p.i,
                            p.j,
                            k,
                            p.swing,
                            p.rightItem,
                            p.baby,
                            sneak,
                            false,
                            false,
                            bo,
                            0));
            OracleSupport.vanilla(
                    m, v[0], v[1], v[2], v[3], v[4], k, swing, 0, sneak, false, false);
            OracleSupport.compare(m, bo, k, sneak, "frame " + n + " (" + s + ")");
        }
    }

    /**
     * One game tick of the entity's own movement fields, in the order vanilla's {@code
     * LivingEntity.tick} / {@code updateLimbs} do.
     */
    private static void tick(ZombieEntity e, Step s, float walkTarget) {
        e.prevBodyYaw = e.bodyYaw;
        e.prevHeadYaw = e.headYaw;
        e.prevPitch = e.pitch;
        e.bodyYaw += s.body();
        e.headYaw += s.head();
        e.pitch = Math.max(-90F, Math.min(90F, e.pitch + s.pitch()));
        e.prevHandSwingAmount = e.handSwingAmount;
        e.handSwingAmount += (walkTarget - e.handSwingAmount) * 0.4F;
        e.handSwing += e.handSwingAmount;
        e.lastHandSwingProgress = e.handSwingProgress;
        if (s.swing() && !e.handSwinging) {
            e.handSwinging = true;
            e.handSwingTicks = -1;
        }
        if (e.handSwinging) {
            e.handSwingTicks++;
            if (e.handSwingTicks >= 6) {
                e.handSwingTicks = 0;
                e.handSwinging = false;
            }
        } else {
            e.handSwingTicks = 0;
        }
        e.handSwingProgress = e.handSwingTicks / 6.0F;
        e.time++;
    }

    /**
     * What vanilla's renderer passes to {@code setAngles} for this frame: limb swing, limb amount,
     * age, head yaw relative to body, pitch.
     */
    private static float[] vanillaArgs(ZombieEntity e, float pt) {
        final float body = angle(e.prevBodyYaw, e.bodyYaw, pt),
                head = angle(e.prevHeadYaw, e.headYaw, pt);
        float amount = e.prevHandSwingAmount + (e.handSwingAmount - e.prevHandSwingAmount) * pt;
        final float limb = e.handSwing - e.handSwingAmount * (1.0F - pt);
        if (amount > 1.0F) {
            amount = 1.0F;
        }
        return new float[] {
            limb, amount, e.time + pt, head - body, e.prevPitch + (e.pitch - e.prevPitch) * pt
        };
    }

    private static float angle(float from, float to, float pt) {
        float d = to - from;
        while (d < -180.0F) {
            d += 360.0F;
        }
        while (d >= 180.0F) {
            d -= 360.0F;
        }
        return from + pt * d;
    }

    private static float swingProgress(ZombieEntity e, float pt) {
        float d = e.handSwingProgress - e.lastHandSwingProgress;
        if (d < 0.0F) {
            d += 1.0F;
        }
        return e.lastHandSwingProgress + d * pt;
    }

    private static Object get(Class<?> c, Object o, String name)
            throws ReflectiveOperationException {
        final java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void set(Class<?> c, Object o, String name, Object v)
            throws ReflectiveOperationException {
        final java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }
}
