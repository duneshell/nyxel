package dev.apex.cull;

/**
 * Occlusion verdict for an entity: the model is culled when nothing sees it, its name tag is still
 * drawn as vanilla draws it (see-through). Not GL.
 */
public final class EntityMask {
    private EntityMask() {}

    public static final int DRAW = 0, NONE = 1, TAG_ONLY = 2;

    public static boolean modelHidden(boolean seenByTerrain) {
        return !seenByTerrain;
    }

    public static int verdict(boolean inFrustum, boolean occluded) {
        return !inFrustum ? NONE : occluded ? TAG_ONLY : DRAW;
    }
}
