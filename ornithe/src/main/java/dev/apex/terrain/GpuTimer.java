package dev.apex.terrain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL44;

/**
 * GPU time of the terrain draws without ever asking the driver for a value: each draw is bracketed
 * by two timestamps, and the results are written by the GPU into a persistently mapped buffer
 * (ARB_query_buffer_object, {@code QUERY_RESULT_NO_WAIT}). The copy is asked for two and three
 * frames after a frame (so the timestamps are normally done; a copy that runs too early leaves the
 * buffer untouched, and the next frame's request fills it) and the result is read four frames
 * after. A result that is not there (still zero) is skipped; nothing waits.
 */
final class GpuTimer {
    /**
     * Timestamps per frame (four draws, two each), frames in the id ring, frames one run can
     * record.
     */
    private static final int PER = 8, RING = 6;

    static final int FRAMES = 12000;

    /**
     * GL_TIMESTAMP, GL_QUERY_RESULT_NO_WAIT (ARB_query_buffer_object),
     * GL_CLIENT_MAPPED_BUFFER_BARRIER_BIT.
     */
    private static final int TIMESTAMP = 0x8E28, NO_WAIT = 0x9194, CLIENT_MAPPED_BARRIER = 0x4000;

    /**
     * GL_MAP_READ_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT, and the target the storage is
     * made on (GL_COPY_READ_BUFFER).
     */
    private static final int MAP = 0x1 | 0x40 | 0x80, TARGET = 36662;

    private static final java.lang.reflect.Method GET = find();

    private final int[] ids = new int[RING * PER];
    private final int[] marks = new int[RING];
    private final int buf;
    private final LongBuffer map;
    private int cur;

    static boolean supported() {
        return GET != null;
    }

    private static java.lang.reflect.Method find() {
        try {
            final Object caps =
                    Class.forName("org.lwjgl.opengl.GLContext")
                            .getMethod("getCapabilities")
                            .invoke(null);
            boolean ok = false;
            for (final java.lang.reflect.Field f :
                    Class.forName("org.lwjgl.opengl.ContextCapabilities").getFields()) {
                ok |=
                        (f.getName().equals("OpenGL45")
                                        || f.getName().equals("GL_ARB_query_buffer_object"))
                                && f.getBoolean(caps);
            }
            if (!ok) {
                return null;
            }
            for (final String cls :
                    new String[] {
                        "org.lwjgl.opengl.GL45C",
                        "org.lwjgl.opengl.GL45",
                        "org.lwjgl.opengl.ARBQueryBufferObject"
                    }) {
                try {
                    return Class.forName(cls)
                            .getMethod(
                                    "glGetQueryBufferObjectui64v",
                                    int.class,
                                    int.class,
                                    int.class,
                                    long.class);
                } catch (ReflectiveOperationException next) {
                    continue;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
        return null;
    }

    GpuTimer() {
        if (GET == null) {
            throw new IllegalStateException("no query buffer objects");
        }
        for (int i = 0; i < ids.length; i++) {
            ids[i] = GL15.glGenQueries();
        }
        buf = GL15.glGenBuffers();
        final long bytes = (long) FRAMES * PER * 8L;
        GL15.glBindBuffer(TARGET, buf);
        GL44.glBufferStorage(TARGET, bytes, MAP);
        final ByteBuffer m = GL30.glMapBufferRange(TARGET, 0L, bytes, MAP, null);
        GL15.glBindBuffer(TARGET, 0);
        if (m == null) {
            throw new IllegalStateException("could not map the timer buffer");
        }
        map = m.order(ByteOrder.nativeOrder()).asLongBuffer();
    }

    /** Starts recording frame {@code n} (counted from the start of the run). */
    void begin(int n) {
        cur = n % RING;
        marks[cur] = 0;
    }

    /** One timestamp into the current frame. */
    void mark() {
        if (marks[cur] < PER) {
            GL33.glQueryCounter(ids[cur * PER + marks[cur]++], TIMESTAMP);
        }
    }

    /**
     * Ends frame {@code n}: the GPU is asked to copy the timestamps of the frames two and three
     * back into the buffer, and the frame four back is read. Returns that frame's terrain GPU time
     * in milliseconds, or NaN when it is not there (or this is one of the first frames).
     */
    float finish(int n) {
        try {
            for (int lag = 2; lag <= 3; lag++) {
                final int f = n - lag;
                if (f < 0) {
                    continue;
                }
                final int r = f % RING, k = marks[r];
                for (int i = 0; i < k; i++) {
                    GET.invoke(null, ids[r * PER + i], buf, NO_WAIT, (long) (f * PER + i) * 8L);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Float.NaN;
        }
        dev.apex.gl.Brk.barrier(CLIENT_MAPPED_BARRIER);
        final int old = n - 4;
        if (old < 0) {
            return Float.NaN;
        }
        long sum = 0L;
        final int base = old * PER;
        int pairs = 0;
        for (int i = 0; i + 1 < PER; i += 2) {
            final long a = map.get(base + i), b = map.get(base + i + 1);
            if (a == 0L && b == 0L) {
                continue; // no draw in this slot, or not copied yet
            }
            if (a == 0L || b == 0L || b < a) {
                return Float.NaN;
            }
            sum += b - a;
            pairs++;
        }
        return pairs == 0 ? Float.NaN : sum / 1.0e6F; // timestamps are nanoseconds
    }

    void delete() {
        for (final int id : ids) {
            GL15.glDeleteQueries(id);
        }
        Staging.later(buf);
    }
}
