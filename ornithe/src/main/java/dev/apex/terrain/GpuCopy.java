package dev.apex.terrain;

import java.nio.IntBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class GpuCopy {
    private GpuCopy() {}

    private static int prog = -1, jobBuf;

    public static boolean available() {
        if (prog < 0) {
            try {
                prog = Gpu.program("buffer copy", null, null, Shaders.ARENA_COPY);
            } catch (Throwable t) {
                prog = 0;
                dev.apex.Apex.LOG.warn(
                        "compute buffer copies unavailable ({}); buffer copies as before",
                        t.toString());
            }
        }
        return prog > 0;
    }

    static void off() {
        prog = 0;
    }

    public static void dispatch(int src, int dst, IntBuffer jobs, int m) {
        if (m <= 0) {
            return;
        }
        if (jobBuf == 0) {
            jobBuf = GL15.glGenBuffers();
        }
        GL15.glBindBuffer(Gpu.SSBO, jobBuf);
        GL15.glBufferData(Gpu.SSBO, jobs, Gpu.DYNAMIC);
        GL15.glBindBuffer(Gpu.SSBO, 0);
        GL20.glUseProgram(prog);
        GL30.glBindBufferBase(Gpu.SSBO, 0, src);
        GL30.glBindBufferBase(Gpu.SSBO, 1, jobBuf);
        GL30.glBindBufferBase(Gpu.SSBO, 2, dst);
        dev.apex.gl.Brk.dispatch(Math.min(65535, m), 1, 1);
        GL30.glBindBufferBase(Gpu.SSBO, 0, 0);
        GL30.glBindBufferBase(Gpu.SSBO, 1, 0);
        GL30.glBindBufferBase(Gpu.SSBO, 2, 0);
        GL15.glBindBuffer(Gpu.SSBO, 0);
        GL20.glUseProgram(0);
    }
}
