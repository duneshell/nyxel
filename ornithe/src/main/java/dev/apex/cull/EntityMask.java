package dev.apex.cull;

/** Hi-Z entity mask rule: an entity may be hidden only if nothing vanilla draws for it (its name tag) would be lost. Not GL. */
public final class EntityMask {
    private EntityMask() {}

    public static boolean hidden(boolean nameTagDrawn, boolean seenByTerrain) {
        return !nameTagDrawn && !seenByTerrain;
    }
}
