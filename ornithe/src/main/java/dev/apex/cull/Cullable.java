package dev.apex.cull;

public interface Cullable {
    boolean apex$isCulled();

    void apex$setCulled(boolean culled);

    void apex$tested(double camX, double camY, double camZ, int tick);

    int apex$hiddenPasses();

    void apex$setHiddenPasses(int n);
}
