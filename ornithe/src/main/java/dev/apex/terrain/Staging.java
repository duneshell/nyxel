package dev.apex.terrain;

import dev.apex.gl.FrameFence;
import dev.apex.gl.Sync;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

final class Staging {
    static final int OK = 0;
    static final int FULL = 1;
    static final int OFF = 2;

    private static final int ALIGN = 256, START = 8 << 20, MAX = 32 << 20;
    private static final int ALREADY = 0x911A, SATISFIED = 0x911C;

    private static final class Gate {
        final long sync;
        boolean done;

        Gate(long sync) {
            this.sync = sync;
        }

        boolean passed() {
            if (!done) {
                final int s = Sync.await(sync, false, 0L);
                if (s == ALREADY || s == SATISFIED) {
                    Sync.delete(sync);
                    done = true;
                }
            }
            return done;
        }
    }

    private static final class Range {
        int start, end;
        final int frame;
        long mark;
        Gate gate;

        Range(int start, int end, int frame) {
            this.start = start;
            this.end = end;
            this.frame = frame;
        }
    }

    private int buf, cap = START;
    private ByteBuffer map;
    private int head, frameNo;
    private boolean dead, grown;
    private long wrapWindowStart;
    private int wraps;
    private final ArrayDeque<Range> ranges = new ArrayDeque<>();
    private int oldBuf;
    private final ArrayDeque<Range> oldRanges = new ArrayDeque<>();

    static boolean supported() {
        try {
            return Sync.available() && org.lwjgl.opengl.GLContext.getCapabilities().OpenGL44;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean init() {
        try {
            buf = create(cap);
            map = GL30.glMapBufferRange(36662, 0L, (long) cap, 0x2 | 0x40 | 0x80, null);
            GL15.glBindBuffer(36662, 0);
            return map != null;
        } catch (Throwable t) {
            dev.apex.Apex.LOG.warn(
                    "terrain: persistent upload ring unavailable ({}), using glBufferSubData",
                    t.toString());
            return false;
        }
    }

    private static int create(int bytes) {
        final int b = GL15.glGenBuffers();
        GL15.glBindBuffer(36662, b);
        org.lwjgl.opengl.GL44.glBufferStorage(36662, (long) bytes, 0x2 | 0x40 | 0x80);
        return b;
    }

    void frame(int n) {
        frameNo = n;
    }

    private static boolean passed(Range r) {
        if (r.mark != 0L) {
            return FrameFence.passed(r.mark);
        }
        return r.gate != null && r.gate.passed();
    }

    int put(int dst, long dstOffset, int[] words, int at, int n) {
        return write(dst, dstOffset, words, at, null, n, false);
    }

    int put(int dst, long dstOffset, IntBuffer src, int n) {
        return write(dst, dstOffset, null, 0, src, n, false);
    }

    int buffer() {
        return buf;
    }

    long reserve(int[] words, int at, IntBuffer src, int n) {
        final int r = write(0, 0L, words, at, src, n, true);
        return r == OK ? lastStart : r == FULL ? -1L : -2L;
    }

    private long lastStart;

    private int write(
            int dst, long dstOffset, int[] words, int at, IntBuffer src, int n, boolean noCopy) {
        final int bytes = n * 4;
        if (dead || buf == 0 && map != null || bytes > MAX / 2) {
            return OFF;
        }
        if (map == null && !init()) {
            dead = true;
            return OFF;
        }
        try {
            release();
            if (bytes > cap / 2) {
                return FULL;
            }
            int start = head;
            if (start + bytes > cap) {
                start = 0;
            }
            final int need = (bytes + ALIGN - 1) & -ALIGN, end = start + need;
            for (final Range r : ranges) {
                if (r.start < end && start < r.end) {
                    noteWrap();
                    return FULL;
                }
            }
            if (start == 0 && head != 0) {
                noteWrap();
            }
            map.position(start);
            if (words != null) {
                map.asIntBuffer().put(words, at, n);
            } else {
                final int lim = src.limit();
                final IntBuffer s = src.duplicate();
                s.limit(s.position() + n);
                map.asIntBuffer().put(s);
                src.limit(lim);
            }
            map.position(0);
            lastStart = start;
            if (!noCopy) {
                GL15.glBindBuffer(36662, buf);
                GL15.glBindBuffer(36663, dst);
                dev.apex.gl.Brk.copyBuffer(36662, 36663, (long) start, dstOffset, (long) bytes);
                GL15.glBindBuffer(36662, 0);
                GL15.glBindBuffer(36663, 0);
            }
            final Range last = ranges.peekLast();
            if (last != null && last.frame == frameNo && last.end == start && start != 0) {
                last.end = end;
            } else {
                final Range r = new Range(start, end, frameNo);
                if (FrameFence.on()) {
                    r.mark = FrameFence.mark();
                }
                ranges.addLast(r);
            }
            head = end >= cap ? 0 : end;
            return OK;
        } catch (Throwable t) {
            dead = true;
            dev.apex.Apex.LOG.warn(
                    "terrain: persistent upload failed ({}), using glBufferSubData from now on",
                    t.toString());
            return OFF;
        }
    }

    private void release() {
        while (!ranges.isEmpty()) {
            final Range r = ranges.peekFirst();
            if (r.frame >= frameNo - 1 || !passed(r)) {
                break;
            }
            ranges.pollFirst();
        }
        if (oldBuf != 0) {
            while (!oldRanges.isEmpty() && passed(oldRanges.peekFirst())) {
                oldRanges.pollFirst();
            }
            if (oldRanges.isEmpty()) {
                dropOld();
            }
        }
    }

    private static final long[] LATER = new long[16];
    private static final int[] LATER_BUF = new int[16];
    private static int laterN;

    static void later(int b) {
        sweep();
        if (laterN == LATER.length) {
            dev.apex.gl.Del.buffer(LATER_BUF[0]);
            System.arraycopy(LATER, 1, LATER, 0, --laterN);
            System.arraycopy(LATER_BUF, 1, LATER_BUF, 0, laterN);
        }
        LATER[laterN] = System.nanoTime() + 2_000_000_000L;
        LATER_BUF[laterN++] = b;
    }

    private static void sweep() {
        int k = 0;
        final long now = System.nanoTime();
        while (k < laterN && LATER[k] < now) {
            dev.apex.gl.Del.buffer(LATER_BUF[k++]);
        }
        if (k > 0) {
            laterN -= k;
            System.arraycopy(LATER, k, LATER, 0, laterN);
            System.arraycopy(LATER_BUF, k, LATER_BUF, 0, laterN);
        }
    }

    private void dropOld() {
        later(oldBuf);
        oldBuf = 0;
    }

    private void noteWrap() {
        final long now = System.nanoTime();
        if (now - wrapWindowStart > 1_000_000_000L) {
            wrapWindowStart = now;
            wraps = 0;
        }
        if (++wraps > 1 && !grown && oldBuf == 0 && cap < MAX) {
            grown = true;
            grow();
        }
    }

    private void grow() {
        try {
            final int nc = cap * 4 > MAX ? MAX : cap * 4;
            final int nb = create(nc);
            final ByteBuffer nm =
                    GL30.glMapBufferRange(36662, 0L, (long) nc, 0x2 | 0x40 | 0x80, null);
            GL15.glBindBuffer(36662, 0);
            if (nm == null) {
                dev.apex.gl.Del.buffer(nb);
                return;
            }
            oldBuf = buf;
            oldRanges.addAll(ranges);
            ranges.clear();
            for (final Range r : oldRanges) {
                if (r.mark == 0L && r.gate == null) {
                    r.mark = FrameFence.on() ? FrameFence.mark() : 0L;
                }
            }
            gateOf(oldRanges);
            buf = nb;
            map = nm;
            cap = nc;
            head = 0;
        } catch (Throwable t) {
            dead = true;
            dev.apex.Apex.LOG.warn(
                    "terrain: upload ring could not grow ({}), using glBufferSubData from now on",
                    t.toString());
        }
    }

    void flush() {
        if (laterN > 0) {
            sweep();
        }
        if (!FrameFence.on()) {
            gateOf(ranges);
        }
    }

    private static void gateOf(java.util.Collection<Range> list) {
        Gate g = null;
        for (final Range r : list) {
            if (r.mark == 0L && r.gate == null) {
                if (g == null) {
                    final long sync = Sync.fence();
                    if (sync == 0L) {
                        r.mark = 1L;
                        continue;
                    }
                    g = new Gate(sync);
                }
                r.gate = g;
            }
        }
    }

    void delete() {
        dead = true;
        map = null;
        for (final Range r : ranges) {
            if (r.gate != null) {
                r.gate.passed();
            }
        }
        ranges.clear();
        oldRanges.clear();
        if (oldBuf != 0) {
            dropOld();
        }
        if (buf != 0) {
            later(buf);
            buf = 0;
        }
    }
}
