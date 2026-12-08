package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class GlMirror {
    private GlMirror() {}

    private static final class Slot {
        Object holder;
        Field f;
        int type;
        Object base;
        long off;
    }

    private static sun.misc.Unsafe U;

    private static void unsafe(Slot s) {
        try {
            if (U == null) {
                final Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                uf.setAccessible(true);
                U = (sun.misc.Unsafe) uf.get(null);
            }
            if (Modifier.isStatic(s.f.getModifiers())) {
                s.base = U.staticFieldBase(s.f);
                s.off = U.staticFieldOffset(s.f);
            } else {
                s.base = s.holder;
                s.off = U.objectFieldOffset(s.f);
            }
        } catch (Throwable t) {
            s.base = null;
        }
    }

    private static Slot[] slots;
    private static boolean tried, ok;

    public static boolean ready() {
        if (!tried) {
            tried = true;
            try {
                final Set<Class<?>> inner = new HashSet<>();
                Collections.addAll(inner, GlStateManager.class.getDeclaredClasses());
                final ArrayList<Slot> out = new ArrayList<>();
                for (Field f : GlStateManager.class.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        collect(null, f, 0, inner, out);
                    }
                }
                slots = out.toArray(new Slot[0]);
                ok = slots.length > 10 && slots.length < 2000;
                if (ok) {
                    findColor();
                }
            } catch (Throwable t) {
                ok = false;
                Apex.LOG.warn("GL state mirror unavailable: {}", t.toString());
            }
        }
        return ok;
    }

    private static final int[] color = {-1, -1, -1, -1};
    private static boolean[] skip;

    private static void findColor() {
        final int n = slots.length;
        skip = new boolean[n];
        try {
            final long[] a = new long[n], b = new long[n];
            snapshot(a);
            final float fr = dev.apex.font.FontBatch.r,
                    fg = dev.apex.font.FontBatch.g,
                    fb = dev.apex.font.FontBatch.b,
                    fa = dev.apex.font.FontBatch.a;
            final long[] leg = new long[LegionState.SLOTS];
            LegionState.snapshot(leg);
            final boolean[] twin = new boolean[n];
            final float[] probe = {0.1234567F, 0.2345678F, 0.3456789F, 0.4567891F};
            GlStateManager.color4f(probe[0], probe[1], probe[2], probe[3]);
            snapshot(b);
            for (int i = 0; i < n; i++) {
                if (a[i] != b[i] && slots[i].type == 2) {
                    for (int c = 0; c < 4; c++) {
                        if (b[i] == Float.floatToRawIntBits(probe[c])) {
                            twin[i] = true;
                            if (color[c] < 0) {
                                color[c] = i;
                            }
                        }
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                if (a[i] != b[i]) {
                    write(i, a[i]);
                }
            }
            if (color[3] >= 0) {
                org.lwjgl.opengl.GL11.glColor4f(
                        Float.intBitsToFloat((int) a[color[0]]),
                        Float.intBitsToFloat((int) a[color[1]]),
                        Float.intBitsToFloat((int) a[color[2]]),
                        Float.intBitsToFloat((int) a[color[3]]));
            }
            dev.apex.font.FontBatch.r = fr;
            dev.apex.font.FontBatch.g = fg;
            dev.apex.font.FontBatch.b = fb;
            dev.apex.font.FontBatch.a = fa;
            for (int i = 7; i <= 10; i++) {
                LegionState.put(i, leg[i]);
            }
            for (int c = 0; c < 4; c++) {
                if (color[c] < 0) {
                    java.util.Arrays.fill(color, -1);
                    return;
                }
            }
            for (int i = 0; i < n; i++) {
                if (twin[i]) {
                    skip[i] = true;
                }
            }
        } catch (Throwable t) {
            java.util.Arrays.fill(color, -1);
            java.util.Arrays.fill(skip, false);
        }
    }

    public static boolean colorKnown() {
        return color[3] >= 0;
    }

    public static int colorSlot(int c) {
        return color[c];
    }

    public static boolean isColor(int idx) {
        return skip != null && skip[idx];
    }

    public static final long UNKNOWN = 0x7FC00000L;

    public static void unsetColor() {
        if (color[3] < 0) {
            return;
        }
        try {
            for (int c = 0; c < 4; c++) {
                write(color[c], UNKNOWN);
            }
        } catch (Throwable ignored) {
        }
    }

    public static int count() {
        return slots.length;
    }

    private static int typeOf(Class<?> t) {
        if (t == boolean.class) return 0;
        if (t == int.class) return 1;
        if (t == float.class) return 2;
        if (t == double.class) return 3;
        if (t == long.class) return 4;
        return -1;
    }

    private static void collect(
            Object holder, Field f, int depth, Set<Class<?>> inner, ArrayList<Slot> out)
            throws Exception {
        final int ty = typeOf(f.getType());
        if (ty >= 0) {
            if (Modifier.isFinal(f.getModifiers())) {
                return;
            }
            final Slot s = new Slot();
            s.holder = holder;
            s.f = f;
            s.type = ty;
            unsafe(s);
            out.add(s);
            return;
        }
        if (depth > 4) {
            return;
        }
        walk(f.get(holder), depth + 1, inner, out);
    }

    private static void walk(Object v, int depth, Set<Class<?>> inner, ArrayList<Slot> out)
            throws Exception {
        if (v == null || depth > 5) {
            return;
        }
        final Class<?> c = v.getClass();
        if (c.isArray()) {
            if (c.getComponentType().isPrimitive()) {
                return;
            }
            for (int i = 0, n = Array.getLength(v); i < n; i++) {
                walk(Array.get(v, i), depth + 1, inner, out);
            }
            return;
        }
        if (!inner.contains(c)) {
            return;
        }
        for (Field f : c.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            f.setAccessible(true);
            collect(v, f, depth, inner, out);
        }
    }

    private static long read(Slot s) throws Exception {
        if (s.base != null) {
            try {
                switch (s.type) {
                    case 0:
                        return U.getBoolean(s.base, s.off) ? 1L : 0L;
                    case 1:
                        return U.getInt(s.base, s.off);
                    case 2:
                        return Float.floatToRawIntBits(U.getFloat(s.base, s.off));
                    case 3:
                        return Double.doubleToRawLongBits(U.getDouble(s.base, s.off));
                    default:
                        return U.getLong(s.base, s.off);
                }
            } catch (UnsupportedOperationException denied) {
                s.base = null;
            }
        }
        switch (s.type) {
            case 0:
                return s.f.getBoolean(s.holder) ? 1L : 0L;
            case 1:
                return s.f.getInt(s.holder);
            case 2:
                return Float.floatToRawIntBits(s.f.getFloat(s.holder));
            case 3:
                return Double.doubleToRawLongBits(s.f.getDouble(s.holder));
            default:
                return s.f.getLong(s.holder);
        }
    }

    public static void snapshot(long[] out) throws Exception {
        for (int i = 0; i < slots.length; i++) {
            out[i] = read(slots[i]);
        }
    }

    public static long stateHash() {
        long h = 0x9E3779B97F4A7C15L;
        try {
            for (int i = 0; i < slots.length; i++) {
                if (skip == null || !skip[i]) {
                    h = (h ^ read(slots[i])) * 0x100000001B3L;
                }
            }
        } catch (Throwable t) {
            return 0L;
        }
        return h;
    }

    public static boolean same(long[] snap) {
        try {
            for (int i = 0; i < slots.length; i++) {
                if (read(slots[i]) != snap[i] && (skip == null || !skip[i])) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static long get(int idx) throws Exception {
        return read(slots[idx]);
    }

    public static String name(int idx) {
        if (idx < 0 || slots == null || idx >= slots.length) {
            return "?";
        }
        final Field f = slots[idx].f;
        return f.getDeclaringClass().getSimpleName() + "." + f.getName();
    }

    public static void write(int idx, long v) throws Exception {
        final Slot s = slots[idx];
        if (s.base != null) {
            try {
                switch (s.type) {
                    case 0:
                        U.putBoolean(s.base, s.off, v != 0L);
                        return;
                    case 1:
                        U.putInt(s.base, s.off, (int) v);
                        return;
                    case 2:
                        U.putFloat(s.base, s.off, Float.intBitsToFloat((int) v));
                        return;
                    case 3:
                        U.putDouble(s.base, s.off, Double.longBitsToDouble(v));
                        return;
                    default:
                        U.putLong(s.base, s.off, v);
                        return;
                }
            } catch (UnsupportedOperationException denied) {
                s.base = null;
            }
        }
        switch (s.type) {
            case 0:
                s.f.setBoolean(s.holder, v != 0L);
                break;
            case 1:
                s.f.setInt(s.holder, (int) v);
                break;
            case 2:
                s.f.setFloat(s.holder, Float.intBitsToFloat((int) v));
                break;
            case 3:
                s.f.setDouble(s.holder, Double.longBitsToDouble(v));
                break;
            default:
                s.f.setLong(s.holder, v);
        }
    }
}
