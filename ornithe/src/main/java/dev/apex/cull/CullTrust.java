package dev.apex.cull;

/**
 * A cached "occluded" result was measured conservatively (see {@link Occlusion#visible}) with a
 * tolerance of {@link #TOLERANCE}, from one camera position, in one tick. It still holds while the
 * camera and the entity's box have together moved by at most {@link #TOLERANCE} (largest change of
 * any coordinate, camera plus box corner); anything else is drawn. Not GL.
 */
public final class CullTrust {
    private CullTrust() {}

    /** How far the camera and the box may have moved together since the test, in blocks. */
    public static final double TOLERANCE = 0.25;

    /**
     * The result holds for this camera if it is in the tested tick and has moved by no more than
     * {@code TOLERANCE - boxShift}.
     */
    public static boolean within(
            double testedX,
            double testedY,
            double testedZ,
            int testedTick,
            double camX,
            double camY,
            double camZ,
            int tick,
            double boxShift) {
        final double room = TOLERANCE - boxShift;
        return testedTick == tick
                && room >= 0.0
                && Math.abs(camX - testedX) <= room
                && Math.abs(camY - testedY) <= room
                && Math.abs(camZ - testedZ) <= room;
    }
}
