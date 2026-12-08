package dev.apex.misc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class QueryMirror {
    private QueryMirror() {}

    private static final int SLOTS = 1024, KEYS = 4096;
    private static final int RESULT = 0x8866, AVAILABLE = 0x8867, NO_WAIT = 0x9194;
    private static final VarHandle LONG =
            MethodHandles.byteBufferViewVarHandle(long[].class, ByteOrder.nativeOrder());
    private static boolean tried, broken;
    private static int buf, nextSlot;
    private static ByteBuffer map;
    private static MethodHandle toBuffer;
    private static final int[] key = new int[KEYS], val = new int[KEYS];
    private static int used;
    public static long answered;
    private static final int[] pid = new int[SLOTS], pslot = new int[SLOTS], pfr = new int[SLOTS];
    private static final boolean[] gaveUp = new boolean[SLOTS];
    private static int head, tail, frame;

    private static boolean ready() {
        if (broken) {
            return false;
        }
        if (!tried) {
            tried = true;
            try {
                final MethodHandles.Lookup l = MethodHandles.publicLookup();
                final Class<?> g45 = Class.forName("org.lwjgl.opengl.GL45C");
                final Class<?> I = int.class, V = void.class, J = long.class;
                final MethodHandle create =
                        l.findStatic(g45, "glCreateBuffers", MethodType.methodType(I));
                final MethodHandle storage =
                        l.findStatic(
                                g45, "glNamedBufferStorage", MethodType.methodType(V, I, J, I));
                final MethodHandle mapRange =
                        l.findStatic(
                                g45,
                                "glMapNamedBufferRange",
                                MethodType.methodType(ByteBuffer.class, I, J, J, I));
                toBuffer =
                        l.findStatic(
                                g45,
                                "glGetQueryBufferObjecti64v",
                                MethodType.methodType(V, I, I, I, J));
                final int b = (int) create.invoke();
                final int flags = 0x1 | 0x40 | 0x80;
                storage.invoke(b, (long) SLOTS * 8L, flags);
                final ByteBuffer m = (ByteBuffer) mapRange.invoke(b, 0L, (long) SLOTS * 8L, flags);
                if (m == null) {
                    broken = true;
                    return false;
                }
                map = m.order(ByteOrder.nativeOrder());
                buf = b;
            } catch (Throwable t) {
                broken = true;
                return false;
            }
        }
        return map != null;
    }

    public static void counted(int id) {
        if (id == 0 || !ready()) {
            return;
        }
        try {
            final int slot = nextSlot;
            nextSlot = (nextSlot + 1) % SLOTS;
            LONG.setVolatile(map, slot * 8, 0L);
            gaveUp[slot] = false;
            final int i = tail++ & (SLOTS - 1);
            pid[i] = id;
            pslot[i] = slot;
            pfr[i] = frame;
            if (tail - head > SLOTS) {
                head = tail - SLOTS;
            }
            put(id, slot);
        } catch (Throwable t) {
            broken = true;
        }
    }

    public static void tick() {
        frame++;
        if (map == null || broken) {
            return;
        }
        try {
            for (int k = head; k != tail; k++) {
                final int i = k & (SLOTS - 1);
                if (pid[i] == 0) {
                    continue;
                }
                final int age = frame - pfr[i];
                if (age < 2) {
                    break;
                }
                final boolean landed = (long) LONG.getVolatile(map, pslot[i] * 8) != 0L;
                if (landed || age > 64) {
                    gaveUp[pslot[i]] = !landed;
                    pid[i] = 0;
                    continue;
                }
                if ((age & age - 1) != 0) {
                    continue;
                }
                toBuffer.invoke(pid[i], buf, NO_WAIT, (long) pslot[i] * 8L);
            }
        } catch (Throwable t) {
            broken = true;
        }
        while (head != tail && pid[head & (SLOTS - 1)] == 0) {
            head++;
        }
    }

    public static long read(int id, int pname) {
        if (broken || map == null) {
            return Long.MIN_VALUE;
        }
        final int slot = get(id);
        if (slot < 0) {
            return Long.MIN_VALUE;
        }
        long v = (long) LONG.getVolatile(map, slot * 8);
        if (v == 0L && gaveUp[slot]) {
            return Long.MIN_VALUE;
        }
        if (pname == AVAILABLE) {
            answered++;
            return v != 0L ? 1L : 0L;
        }
        if (pname == NO_WAIT) {
            answered++;
            return v;
        }
        if (pname != RESULT || v == 0L) {
            return Long.MIN_VALUE;
        }
        answered++;
        return v;
    }

    private static void put(int id, int slot) {
        int h = (id * 0x9E3779B1) >>> 20 & (KEYS - 1);
        while (key[h] != 0 && key[h] != id) {
            h = (h + 1) & (KEYS - 1);
        }
        if (key[h] == 0) {
            if (used >= KEYS / 2) {
                java.util.Arrays.fill(key, 0);
                used = 0;
                h = (id * 0x9E3779B1) >>> 20 & (KEYS - 1);
            }
            used++;
            key[h] = id;
        }
        val[h] = slot + 1;
    }

    private static int get(int id) {
        int h = (id * 0x9E3779B1) >>> 20 & (KEYS - 1);
        while (key[h] != 0) {
            if (key[h] == id) {
                return val[h] - 1;
            }
            h = (h + 1) & (KEYS - 1);
        }
        return -1;
    }
}
