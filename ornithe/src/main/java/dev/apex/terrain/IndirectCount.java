package dev.apex.terrain;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

final class IndirectCount {
    private IndirectCount() {}

    static final int PARAMETER = 0x80EE;

    private static final MethodHandle DRAW = find();

    static boolean available() {
        return DRAW != null;
    }

    private static boolean has(String f) {
        try {
            final Object caps =
                    Class.forName("org.lwjgl.opengl.GLContext")
                            .getMethod("getCapabilities")
                            .invoke(null);
            return Class.forName("org.lwjgl.opengl.ContextCapabilities")
                    .getField(f)
                    .getBoolean(caps);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static MethodHandle find(String base, MethodType type) {
        final String[][] tries =
                has("OpenGL46")
                        ? new String[][] {
                            {"org.lwjgl.opengl.GL46C", base}, {"org.lwjgl.opengl.GL46", base}
                        }
                        : has("GL_ARB_indirect_parameters")
                                ? new String[][] {
                                    {"org.lwjgl.opengl.ARBIndirectParameters", base + "ARB"}
                                }
                                : new String[0][];
        for (final String[] t : tries) {
            try {
                return MethodHandles.publicLookup().findStatic(Class.forName(t[0]), t[1], type);
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
    }

    private static MethodHandle find() {
        return find(
                "glMultiDrawArraysIndirectCount",
                MethodType.methodType(
                        void.class, int.class, long.class, long.class, int.class, int.class));
    }

    static void draw(int mode, int max, int stride) throws Throwable {
        dev.apex.gl.LazyState.sync();
        DRAW.invokeExact(mode, 0L, 0L, max, stride);
    }

    static void drawAt(int mode, long at, long countAt, int max, int stride) throws Throwable {
        dev.apex.gl.LazyState.sync();
        DRAW.invokeExact(mode, at, countAt, max, stride);
    }
}
