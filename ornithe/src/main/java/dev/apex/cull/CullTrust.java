package dev.apex.cull;

/** A cached "occluded" result holds only for the camera and the entity state it was measured with; anything else is drawn. Not GL. */
public final class CullTrust {
    private CullTrust() {}

    public static boolean same(double testedX, double testedY, double testedZ, int testedTick,
                               double camX, double camY, double camZ, int tick) {
        return testedTick == tick && testedX == camX && testedY == camY && testedZ == camZ;
    }
}
