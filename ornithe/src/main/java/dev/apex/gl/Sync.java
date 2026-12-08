package dev.apex.gl;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class Sync {
    private Sync() {}

    private static final MethodHandle FENCE, WAIT, DELETE;

    static {
        MethodHandle f = null, w = null, d = null;
        try {
            final MethodHandles.Lookup l = MethodHandles.publicLookup();
            final Class<?> g = Class.forName("org.lwjgl.opengl.GL32");
            f =
                    l.findStatic(
                            g,
                            "glFenceSync",
                            MethodType.methodType(long.class, int.class, int.class));
            w =
                    l.findStatic(
                            g,
                            "glClientWaitSync",
                            MethodType.methodType(int.class, long.class, int.class, long.class));
            d = l.findStatic(g, "glDeleteSync", MethodType.methodType(void.class, long.class));
        } catch (Throwable t) {
            f = w = d = null;
        }
        FENCE = f;
        WAIT = w;
        DELETE = d;
    }

    public static boolean available() {
        return FENCE != null;
    }

    public static long fence() {
        try {
            return (long) FENCE.invoke(0x9117, 0);
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static int await(long sync, boolean flush, long timeoutNs) {
        try {
            return (int) WAIT.invoke(sync, flush ? 1 : 0, timeoutNs);
        } catch (Throwable t) {
            return 0x911D;
        }
    }

    public static void delete(long sync) {
        try {
            DELETE.invoke(sync);
        } catch (Throwable ignored) {
        }
    }
}
