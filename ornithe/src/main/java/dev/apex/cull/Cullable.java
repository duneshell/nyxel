package dev.apex.cull;

public interface Cullable {
    boolean apex$isCulled();

    void apex$setCulled(boolean culled);

    int apex$hiddenPasses();

    void apex$setHiddenPasses(int n);
}
