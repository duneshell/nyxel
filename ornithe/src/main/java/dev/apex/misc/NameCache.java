package dev.apex.misc;

import dev.apex.Apex;
import net.minecraft.text.Text;

public final class NameCache {
    private NameCache() {}

    public static boolean inLabel;
    private static final int SLOTS = 2048;
    private static final Object[] owner = new Object[SLOTS];
    private static final int[] tick = new int[SLOTS];
    private static final Text[] value = new Text[SLOTS];

    public static Text get(Object entity) {
        if (!inLabel) {
            return null;
        }
        int s = System.identityHashCode(entity) & (SLOTS - 1);
        if (owner[s] == entity && tick[s] == Apex.tick) {
            return value[s];
        }
        return null;
    }

    public static void put(Object entity, Text t) {
        if (!inLabel || t == null) {
            return;
        }
        int s = System.identityHashCode(entity) & (SLOTS - 1);
        owner[s] = entity;
        tick[s] = Apex.tick;
        value[s] = t;
    }
}
