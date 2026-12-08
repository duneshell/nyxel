package dev.apex.cull;

public interface Cullable {
    boolean apex$isCulled();

    void apex$setCulled(boolean culled);

    void apex$tested(double camX, double camY, double camZ, int tick);

    /**
     * The box the result was measured for, six doubles from {@code o}; a thing that never moves may
     * ignore it.
     */
    default void apex$testedBox(double[] box, int o) {}

    int apex$hiddenPasses();

    void apex$setHiddenPasses(int n);
}
