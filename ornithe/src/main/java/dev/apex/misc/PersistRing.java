package dev.apex.misc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.ARBBufferStorage;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL44;
import org.lwjgl.opengl.GLContext;

public final class PersistRing {
    private static final int SEG = 8;

    private final long size;
    private final long segSize;
    private int buf;
    private ByteBuffer map;
    private boolean failed, tried;
    private long off;
    private int seg;
    private final long[] fen = new long[SEG];
    private final long[] ffm = new long[SEG];

    public PersistRing(long size) {
        this.size = size;
        this.segSize = size / SEG;
    }

    public int buffer() {
        return failed ? 0 : buf;
    }

    public boolean usable() {
        if (!tried) {
            tried = true;
            init();
        }
        return !failed && buf != 0;
    }

    private void init() {
        try {
            final org.lwjgl.opengl.ContextCapabilities caps = GLContext.getCapabilities();
            if (!caps.OpenGL44 && !caps.GL_ARB_buffer_storage) {
                failed = true;
                return;
            }
            final int prev = GL11.glGetInteger(36663);
            buf = GL15.glGenBuffers();
            GL15.glBindBuffer(36663, buf);
            final int flags = 2 | 64 | 128;
            if (caps.OpenGL44) {
                GL44.glBufferStorage(36663, size, flags);
            } else {
                ARBBufferStorage.glBufferStorage(36663, size, flags);
            }
            map = GL30.glMapBufferRange(36663, 0L, size, flags, null);
            GL15.glBindBuffer(36663, prev);
            if (map == null) {
                failed = true;
                return;
            }
            map.order(ByteOrder.nativeOrder());
        } catch (Throwable t) {
            failed = true;
            dev.apex.Apex.LOG.warn(
                    "persistent stream buffer unavailable, the old upload path is used: {}",
                    t.toString());
        }
    }

    private void mark(int s) {
        if (dev.apex.gl.FrameFence.on()) {
            ffm[s] = dev.apex.gl.FrameFence.mark();
            return;
        }
        if (fen[s] != 0L) {
            dev.apex.gl.Sync.delete(fen[s]);
        }
        fen[s] = dev.apex.gl.Sync.fence();
    }

    private void waitSeg(int s) {
        if (ffm[s] != 0L) {
            dev.apex.gl.FrameFence.await(ffm[s], 1_000_000_000L);
            ffm[s] = 0L;
        }
        if (fen[s] != 0L) {
            if (dev.apex.gl.Sync.await(fen[s], false, 0L) == 0x911B) {
                dev.apex.gl.Sync.await(fen[s], true, 1_000_000_000L);
            }
            dev.apex.gl.Sync.delete(fen[s]);
            fen[s] = 0L;
        }
    }

    public long put(ByteBuffer src, int bytes, int align) {
        if (bytes <= 0 || !usable() || bytes > segSize) {
            return -1L;
        }
        try {
            long at = (off + align - 1) / align * align;
            if (at + bytes > size) {
                at = 0L;
            }
            final int s1 = (int) ((at + bytes - 1) / segSize);
            if (at < off || s1 != seg) {
                int guard = 0;
                do {
                    mark(seg);
                    seg = (seg + 1) % SEG;
                    waitSeg(seg);
                } while (seg != s1 && ++guard < SEG + 1);
            }
            final ByteBuffer d = map.duplicate();
            d.position((int) at);
            final int p = src.position(), l = src.limit();
            src.position(0);
            src.limit(bytes);
            d.put(src);
            src.limit(l);
            src.position(p);
            off = at + bytes;
            return at;
        } catch (Throwable t) {
            failed = true;
            dev.apex.Apex.LOG.warn("persistent stream buffer switched off: {}", t.toString());
            return -1L;
        }
    }
}
