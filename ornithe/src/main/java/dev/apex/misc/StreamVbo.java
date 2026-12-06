package dev.apex.misc;

import org.lwjgl.opengl.GL15;

import java.nio.Buffer;
import java.nio.ByteBuffer;

public final class StreamVbo {
    private StreamVbo() {}

    private static final int ARRAY_BUFFER = 34962;
    private static final int STREAM_DRAW = 35040;
    private static final int SIZE = 8 << 20;

    private static int id;
    private static int pos;
    private static final PersistRing RING = new PersistRing(16L << 20);
    private static int align = 16;
    private static boolean ringUsed;
    private static int saved;
    private static boolean broken;
    public static boolean suspended;
    public static int compileDepth;

    public static int begin(ByteBuffer src, int bytes, int align) {
        if (align > 1 && id != 0) {
            pos = (pos + align - 1) / align * align;
        }
        StreamVbo.align = align > 0 ? align : 16;
        try {
            return begin(src, bytes);
        } finally {
            StreamVbo.align = 16;
        }
    }

    public static int begin(ByteBuffer src, int bytes) {
        if (dev.apex.gl.LazyDraw.n != 0) {
            dev.apex.gl.LazyDraw.flush();
        }
        if (broken || suspended || compileDepth > 0 || bytes <= 0 || bytes > SIZE / 2) {
            return -1;
        }
        try {
            saved = Bindings.arrayBuffer();
            final long pr = RING.put(src, bytes, align);
            if (pr >= 0L) {
                ringUsed = true;
                GL15.glBindBuffer(ARRAY_BUFFER, RING.buffer());
                return (int) pr;
            }
            if (ringUsed) {
                return -1;
            }
            if (id == 0) {
                id = GL15.glGenBuffers();
                GL15.glBindBuffer(ARRAY_BUFFER, id);
                GL15.glBufferData(ARRAY_BUFFER, (long) SIZE, STREAM_DRAW);
                pos = 0;
            } else {
                GL15.glBindBuffer(ARRAY_BUFFER, id);
            }
            if (pos + bytes > SIZE) {
                GL15.glBufferData(ARRAY_BUFFER, (long) SIZE, STREAM_DRAW);
                pos = 0;
            }
            final Buffer b = src;
            final int p = b.position();
            final int l = b.limit();
            b.position(0);
            b.limit(bytes);
            GL15.glBufferSubData(ARRAY_BUFFER, (long) pos, src);
            b.limit(l);
            b.position(p);
            final int at = pos;
            pos = (pos + bytes + 15) & ~15;
            return at;
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            try {
                GL15.glBindBuffer(ARRAY_BUFFER, saved);
            } catch (RuntimeException | LinkageError ignored) {
            }
            return -1;
        }
    }

    public static void end() {
        GL15.glBindBuffer(ARRAY_BUFFER, saved);
    }
}
