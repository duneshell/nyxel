package dev.apex.misc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * A vertex array whose attribute 0 is enabled on a small buffer, for the draws that build their
 * vertices from gl_VertexID (P0.8): compatibility-profile drivers draw nothing without attribute 0.
 * The divisor is at its maximum, so it always reads element 0. The LWJGL 3 calls go through method
 * handles, as in the other Hitch classes.
 */
final class HitchVao {
    private HitchVao() {}

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws ReflectiveOperationException {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    static int create() throws Throwable {
        final Class<?> V = void.class, I = int.class, J = long.class;
        final MethodHandle geti = h("GL11C", "glGetInteger", I, I);
        final int prevVao = (int) geti.invoke(34229), prevBuf = (int) geti.invoke(34964);
        final int vao = (int) h("GL30C", "glGenVertexArrays", I).invoke();
        final MethodHandle bindVao = h("GL30C", "glBindVertexArray", V, I),
                bindBuf = h("GL15C", "glBindBuffer", V, I, I);
        bindVao.invoke(vao);
        final int buf = (int) h("GL15C", "glGenBuffers", I).invoke();
        bindBuf.invoke(0x8892, buf);
        h("GL15C", "glBufferData", V, I, J, I).invoke(0x8892, 16L, 0x88E4);
        h("GL20C", "glVertexAttribPointer", V, I, I, I, boolean.class, I, J)
                .invoke(0, 1, 0x1406, false, 0, 0L);
        h("GL33C", "glVertexAttribDivisor", V, I, I).invoke(0, Integer.MAX_VALUE);
        h("GL20C", "glEnableVertexAttribArray", V, I).invoke(0);
        bindBuf.invoke(0x8892, prevBuf);
        bindVao.invoke(prevVao);
        return vao;
    }
}
