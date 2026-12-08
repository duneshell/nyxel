package dev.apex.cull;

/**
 * Whether vanilla would draw an entity's name tag; such an entity must never be hidden by
 * occlusion. Not GL.
 */
public final class NameTag {
    private NameTag() {}

    public static boolean drawn(boolean hasCustomName, boolean customNameVisible) {
        return hasCustomName && customNameVisible;
    }

    public static boolean drawn(net.minecraft.entity.Entity e) {
        return drawn(e.hasCustomName(), e.isCustomNameVisible());
    }
}
