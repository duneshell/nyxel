package dev.apex.cull;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.BitSet;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * FIX P1.27: whatever the world looks like, a result "hidden" for the enlarged box from a tested
 * camera position must still be hidden for the real box from any camera position and box position
 * within {@link CullTrust#TOLERANCE} of it. Random voxel worlds, boxes and moves; "hidden" is the
 * cull worker's own test ({@link Occlusion}).
 */
class OcclusionMarginTest {
    static final int N = 20;

    record Case(
            long seed,
            int density,
            double cx,
            double cy,
            double cz,
            double bx,
            double by,
            double bz,
            double sx,
            double sy,
            double sz,
            double dcx,
            double dcy,
            double dcz,
            double dbx,
            double dby,
            double dbz) {}

    @Provide
    Arbitrary<Case> cases() {
        final Arbitrary<Double> pos = Arbitraries.doubles().between(0.0, 1.0);
        final Arbitrary<Double> mv = Arbitraries.doubles().between(-1.0, 1.0);
        return Combinators.combine(
                        Arbitraries.longs(),
                        Arbitraries.integers().between(1, 6),
                        Combinators.combine(pos, pos, pos).as((a, b, c) -> new double[] {a, b, c}),
                        Combinators.combine(pos, pos, pos).as((a, b, c) -> new double[] {a, b, c}),
                        Combinators.combine(
                                        Arbitraries.doubles().between(0.3, 2.0),
                                        Arbitraries.doubles().between(0.3, 2.0),
                                        Arbitraries.doubles().between(0.3, 2.0))
                                .as((a, b, c) -> new double[] {a, b, c}),
                        Combinators.combine(mv, mv, mv).as((a, b, c) -> new double[] {a, b, c}),
                        Combinators.combine(mv, mv, mv).as((a, b, c) -> new double[] {a, b, c}))
                .as(
                        (seed, den, c, b, s, dc, db) ->
                                new Case(
                                        seed,
                                        den,
                                        2 + c[0] * (N - 4),
                                        2 + c[1] * (N - 4),
                                        2 + c[2] * (N - 4),
                                        2 + b[0] * (N - 6),
                                        2 + b[1] * (N - 6),
                                        2 + b[2] * (N - 6),
                                        s[0],
                                        s[1],
                                        s[2],
                                        dc[0],
                                        dc[1],
                                        dc[2],
                                        db[0],
                                        db[1],
                                        db[2]));
    }

    /**
     * The first design (box enlarged by a margin, plain test) failed here: a hole between solid
     * voxels is crossed by the moved camera's ray.
     */
    @net.jqwik.api.Example
    void pinnedCounterexampleOfTheMarginDesign() {
        check(
                new Case(
                        -47, 2, 11.6, 4.08, 4.08, 2.28, 4.94, 5.64, 0.3, 1.01, 1.36, 0.0, 0.0, 0.38,
                        0.05, 0.0, 0.6));
    }

    @Property(tries = 10000)
    void enlargedHiddenImpliesRealHiddenAfterAMoveWithinTolerance(@ForAll("cases") Case c) {
        check(c);
    }

    private static void check(Case c) {
        final BitSet solid = new BitSet(N * N * N);
        final java.util.Random r = new java.util.Random(c.seed());
        for (int i = 0; i < N * N * N; i++) {
            solid.set(i, r.nextInt(10) < c.density());
        }
        final Occlusion.Opaque w =
                (x, y, z) ->
                        x < 0
                                || y < 0
                                || z < 0
                                || x >= N
                                || y >= N
                                || z >= N
                                || solid.get((x * N + y) * N + z);
        // scale the move so that camera shift + box shift is at most the tolerance
        final double m =
                Math.max(Math.max(Math.abs(c.dcx()), Math.abs(c.dcy())), Math.abs(c.dcz()))
                        + Math.max(
                                Math.max(Math.abs(c.dbx()), Math.abs(c.dby())), Math.abs(c.dbz()));
        final double k =
                m > 1e-12 ? CullTrust.TOLERANCE / Math.max(m, 1e-12) * (m > 1 ? 1 : m) : 0.0;
        final double dcx = c.dcx() * k,
                dcy = c.dcy() * k,
                dcz = c.dcz() * k,
                dbx = c.dbx() * k,
                dby = c.dby() * k,
                dbz = c.dbz() * k;
        final double shift =
                Math.max(Math.max(Math.abs(dcx), Math.abs(dcy)), Math.abs(dcz))
                        + Math.max(Math.max(Math.abs(dbx), Math.abs(dby)), Math.abs(dbz));
        assertFalse(shift > CullTrust.TOLERANCE + 1e-9);
        final boolean hiddenAtTest =
                !Occlusion.visible(
                        w,
                        c.cx(),
                        c.cy(),
                        c.cz(),
                        c.bx(),
                        c.by(),
                        c.bz(),
                        c.bx() + c.sx(),
                        c.by() + c.sy(),
                        c.bz() + c.sz(),
                        CullTrust.TOLERANCE);
        if (!hiddenAtTest) {
            return;
        }
        final boolean visibleNow =
                Occlusion.visible(
                        w,
                        c.cx() + dcx,
                        c.cy() + dcy,
                        c.cz() + dcz,
                        c.bx() + dbx,
                        c.by() + dby,
                        c.bz() + dbz,
                        c.bx() + dbx + c.sx(),
                        c.by() + dby + c.sy(),
                        c.bz() + dbz + c.sz(),
                        0.0);
        assertFalse(visibleNow, "trusted a hidden result for a box that is visible now: " + c);
    }
}
