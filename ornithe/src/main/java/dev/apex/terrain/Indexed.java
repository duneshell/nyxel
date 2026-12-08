package dev.apex.terrain;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

final class Indexed {
    private Indexed() {}

    private static final MethodHandle MULTI, COUNT, ADDR;

    static {
        MethodHandle m = null, c = null, a = null;
        final MethodHandles.Lookup l = MethodHandles.publicLookup();
        for (final String cls : new String[] {"org.lwjgl.opengl.GL32C", "org.lwjgl.opengl.GL32"}) {
            try {
                m =
                        l.findStatic(
                                Class.forName(cls),
                                "nglMultiDrawElementsBaseVertex",
                                MethodType.methodType(
                                        void.class,
                                        int.class,
                                        long.class,
                                        int.class,
                                        long.class,
                                        int.class,
                                        long.class));
                break;
            } catch (Throwable ignored) {
            }
        }
        c =
                IndirectCount.find(
                        "glMultiDrawElementsIndirectCount",
                        MethodType.methodType(
                                void.class,
                                int.class,
                                int.class,
                                long.class,
                                long.class,
                                int.class,
                                int.class));
        try {
            a =
                    l.findStatic(
                            Class.forName("org.lwjgl.system.MemoryUtil"),
                            "memAddress",
                            MethodType.methodType(long.class, Buffer.class));
        } catch (Throwable ignored) {
        }
        MULTI = m;
        COUNT = c;
        ADDR = a;
    }

    static boolean available() {
        return MULTI != null && ADDR != null;
    }

    static boolean countAvailable() {
        return COUNT != null;
    }

    static final int UNSIGNED_INT = 5125, ELEMENT_ARRAY = 34963;
    private static int ebo, quads;

    static void ensure(int need) {
        if (ebo != 0 && quads >= need) {
            return;
        }
        final int q = Math.max(65536, Integer.highestOneBit(Math.max(1, need) - 1) << 1);
        final IntBuffer ready = IndexedPre.pre;
        final IntBuffer b;
        if (q == 65536 && ready != null) {
            b = ready.duplicate();
        } else {
            b = Gpu.ints(q * 6);
            for (int i = 0; i < q; i++) {
                final int v = i * 4;
                b.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3);
            }
            b.flip();
        }
        if (ebo == 0) {
            ebo = org.lwjgl.opengl.GL15.glGenBuffers();
        }
        org.lwjgl.opengl.GL15.glBindBuffer(ELEMENT_ARRAY, ebo);
        org.lwjgl.opengl.GL15.glBufferData(ELEMENT_ARRAY, b, 35044);
        quads = q;
    }

    static void bind() {
        if (ebo != 0) {
            org.lwjgl.opengl.GL15.glBindBuffer(ELEMENT_ARRAY, ebo);
        }
    }

    private static ByteBuffer zeros = ByteBuffer.allocateDirect(8 * 4096);

    static void multiDraw(int mode, IntBuffer counts, IntBuffer bases, int n) throws Throwable {
        dev.apex.gl.LazyState.sync();
        if (zeros.capacity() < n * 8) {
            zeros = ByteBuffer.allocateDirect(Integer.highestOneBit(n * 8 - 1) << 1);
        }
        MULTI.invokeExact(
                mode,
                (long) ADDR.invokeExact((Buffer) counts),
                UNSIGNED_INT,
                (long) ADDR.invokeExact((Buffer) zeros),
                n,
                (long) ADDR.invokeExact((Buffer) bases));
    }

    static void multiDrawAt(int mode, IntBuffer counts, java.nio.LongBuffer offsets, int n)
            throws Throwable {
        dev.apex.gl.LazyState.sync();
        if (zeros.capacity() < n * 8) {
            zeros = ByteBuffer.allocateDirect(Integer.highestOneBit(n * 8 - 1) << 1);
        }
        MULTI.invokeExact(
                mode,
                (long) ADDR.invokeExact((Buffer) counts),
                UNSIGNED_INT,
                (long) ADDR.invokeExact((Buffer) offsets),
                n,
                (long) ADDR.invokeExact((Buffer) zeros));
    }

    static void drawCount(int mode, int max, int stride) throws Throwable {
        dev.apex.gl.LazyState.sync();
        COUNT.invokeExact(mode, UNSIGNED_INT, 0L, 0L, max, stride);
    }

    static void drawCountAt(int mode, long at, long countAt, int max, int stride) throws Throwable {
        dev.apex.gl.LazyState.sync();
        COUNT.invokeExact(mode, UNSIGNED_INT, at, countAt, max, stride);
    }

    static void delete() {
        if (ebo != 0) {
            dev.apex.gl.Del.buffer(ebo);
            ebo = 0;
            quads = 0;
        }
    }
}
