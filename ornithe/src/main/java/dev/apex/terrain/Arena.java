package dev.apex.terrain;

import dev.apex.gl.FrameFence;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL31;

final class Arena {
    static final int PAGE_QUADS = 32, QUAD_BYTES = 64, PAGE_BYTES = PAGE_QUADS * QUAD_BYTES;
    static final int LIMBO_FRAMES = 4;
    private static final int RGBA32UI = 36208,
            RGBA32I = 36226,
            COPY_READ = 36662,
            COPY_WRITE = 36663;

    int quads;
    int vertBuf, vertTex, pageBuf, pageTex;
    private PagePool pool;
    private Extents free;
    private int pages;
    private final long maxBytes;
    private ByteBuffer stage = Gpu.bytes(1 << 16);
    private IntBuffer pageStage = Gpu.ints(4096);
    private boolean exhausted;
    private final Staging staging = Staging.supported() ? new Staging() : null;
    private final ArrayList<long[]> retired = new ArrayList<>();
    private final java.util.concurrent.atomic.AtomicInteger pins =
            new java.util.concurrent.atomic.AtomicInteger();

    void pin() {
        pins.incrementAndGet();
    }

    void unpin() {
        pins.decrementAndGet();
    }

    private int frameNo;

    Arena(long initialBytes, long maxBytes) {
        this.maxBytes = maxBytes;
        this.pages = (int) (initialBytes / PAGE_BYTES);
        pool = new PagePool(pages);
        free = pool.free;
        vertBuf = GL15.glGenBuffers();
        pageBuf = GL15.glGenBuffers();
        vertTex = GL11.glGenTextures();
        pageTex = GL11.glGenTextures();
        GL15.glBindBuffer(Gpu.ARRAY, vertBuf);
        GL15.glBufferData(Gpu.ARRAY, (long) pages * PAGE_BYTES, Gpu.STATIC);
        GL15.glBindBuffer(Gpu.ARRAY, pageBuf);
        GL15.glBufferData(Gpu.ARRAY, (long) pages * 16, Gpu.STATIC);
        GL15.glBindBuffer(Gpu.ARRAY, 0);
        attach();
    }

    private void attach() {
        GL11.glBindTexture(Gpu.TEXTURE_BUFFER, vertTex);
        GL31.glTexBuffer(Gpu.TEXTURE_BUFFER, RGBA32UI, vertBuf);
        GL11.glBindTexture(Gpu.TEXTURE_BUFFER, pageTex);
        GL31.glTexBuffer(Gpu.TEXTURE_BUFFER, RGBA32I, pageBuf);
        GL11.glBindTexture(Gpu.TEXTURE_BUFFER, 0);
    }

    long bytes() {
        return (long) pages * PAGE_BYTES;
    }

    Staging staging() {
        return staging;
    }

    void tick(int frame) {
        frameNo = frame;
        flushCopies();
        if (staging != null) {
            staging.frame(frame);
        }
        if (pins.get() > 0) {
            return;
        }
        pool.reap(frame, LIMBO_FRAMES, FrameFence::passed);
        for (int i = retired.size() - 1; i >= 0; i--) {
            final long[] r = retired.get(i);
            if (frame - r[4] >= LIMBO_FRAMES && (r[5] == 0L || FrameFence.passed(r[5]))) {
                dev.apex.gl.Del.buffer((int) r[0]);
                dev.apex.gl.Del.buffer((int) r[1]);
                dev.apex.gl.Del.texture((int) r[2]);
                dev.apex.gl.Del.texture((int) r[3]);
                retired.remove(i);
            }
        }
    }

    int usedPages() {
        return pages - free.free() - limboPages();
    }

    int alloc(int quadCount) {
        final int need = (quadCount + PAGE_QUADS - 1) / PAGE_QUADS;
        int at = free.alloc(need);
        while (at < 0 && grow(need)) {
            at = free.alloc(need);
        }
        return at;
    }

    void release(int page, int count) {
        pool.hold(
                page,
                (count + PAGE_QUADS - 1) / PAGE_QUADS,
                frameNo,
                FrameFence.on() ? FrameFence.mark() : 0L);
    }

    void discard(int page, int count) {
        pool.drop(page, (count + PAGE_QUADS - 1) / PAGE_QUADS);
    }

    /**
     * Gives back a page whose {@link #write} succeeded: its copy may still be queued, so it is
     * held, not freed.
     */
    void abandonWritten(int page, int count) {
        pool.abandon(
                page,
                (count + PAGE_QUADS - 1) / PAGE_QUADS,
                true,
                frameNo,
                FrameFence.on() ? FrameFence.mark() : 0L);
    }

    int[] fragmentation(int[] out) {
        out[0] = free.free();
        out[1] = free.runs();
        out[2] = free.largest();
        out[3] = pages;
        out[4] = limboPages();
        return out;
    }

    int relocate(int page, int quadCount) {
        if (pins.get() > 0) {
            return -1;
        }
        final int need = (quadCount + PAGE_QUADS - 1) / PAGE_QUADS;
        final int at = free.alloc(need);
        if (at < 0) {
            return -1;
        }
        if (at >= page) {
            free.release(at, need);
            return -1;
        }
        if (GpuCopy.available()) {
            flushCopies();
            queue(
                    0,
                    vertBuf,
                    page * (PAGE_BYTES / 4),
                    at * (PAGE_BYTES / 4),
                    need * (PAGE_BYTES / 4));
            queue(1, pageBuf, page * 4, at * 4, need * 4);
            flushCopies();
        } else {
            GL15.glBindBuffer(COPY_READ, vertBuf);
            GL15.glBindBuffer(COPY_WRITE, vertBuf);
            dev.apex.gl.Brk.copyBuffer(
                    COPY_READ,
                    COPY_WRITE,
                    (long) page * PAGE_BYTES,
                    (long) at * PAGE_BYTES,
                    (long) need * PAGE_BYTES);
            GL15.glBindBuffer(COPY_READ, pageBuf);
            GL15.glBindBuffer(COPY_WRITE, pageBuf);
            dev.apex.gl.Brk.copyBuffer(
                    COPY_READ, COPY_WRITE, (long) page * 16, (long) at * 16, (long) need * 16);
            GL15.glBindBuffer(COPY_READ, 0);
            GL15.glBindBuffer(COPY_WRITE, 0);
        }
        release(page, quadCount);
        return at;
    }

    int limboPages() {
        return pool.heldPages();
    }

    private boolean grow(int need) {
        long target = Math.max(bytes() * 2, bytes() + (long) need * PAGE_BYTES * 2);
        target = Math.min(target, maxBytes);
        if (target <= bytes()) {
            if (!exhausted) {
                exhausted = true;
                dev.apex.Apex.LOG.warn(
                        "terrain: mesh buffer is full at {} MB; some sections will not be drawn",
                        bytes() >> 20);
            }
            return false;
        }
        flushCopies();
        final int newPages = (int) (target / PAGE_BYTES);
        final int nv = GL15.glGenBuffers(), np = GL15.glGenBuffers();
        GL15.glBindBuffer(Gpu.ARRAY, nv);
        GL15.glBufferData(Gpu.ARRAY, (long) newPages * PAGE_BYTES, Gpu.STATIC);
        GL15.glBindBuffer(Gpu.ARRAY, np);
        GL15.glBufferData(Gpu.ARRAY, (long) newPages * 16, Gpu.STATIC);
        GL15.glBindBuffer(Gpu.ARRAY, 0);
        GL15.glBindBuffer(36662, vertBuf);
        GL15.glBindBuffer(36663, nv);
        dev.apex.gl.Brk.copyBuffer(36662, 36663, 0L, 0L, (long) pages * PAGE_BYTES);
        GL15.glBindBuffer(36662, pageBuf);
        GL15.glBindBuffer(36663, np);
        dev.apex.gl.Brk.copyBuffer(36662, 36663, 0L, 0L, (long) pages * 16L);
        GL15.glBindBuffer(36662, 0);
        GL15.glBindBuffer(36663, 0);
        retired.add(
                new long[] {
                    vertBuf,
                    pageBuf,
                    vertTex,
                    pageTex,
                    frameNo,
                    FrameFence.on() ? FrameFence.mark() : 0L
                });
        vertBuf = nv;
        pageBuf = np;
        vertTex = GL11.glGenTextures();
        pageTex = GL11.glGenTextures();
        free.grow(newPages);
        pages = newPages;
        attach();
        return true;
    }

    boolean write(int page, int[] words, int quadCount, int ox, int oy, int oz) {
        final int n = quadCount * Mesh.WORDS;
        int r;
        if (staging != null && GpuCopy.available()) {
            final long at = staging.reserve(words, 0, null, n);
            if (at == -1L) {
                return false;
            }
            if (at >= 0L) {
                queue(0, staging.buffer(), (int) (at >> 2), page * (PAGE_BYTES / 4), n);
                pages(page, quadCount, ox, oy, oz);
                return true;
            }
            r = Staging.OFF;
        } else {
            r =
                    staging == null
                            ? Staging.OFF
                            : staging.put(vertBuf, (long) page * PAGE_BYTES, words, 0, n);
        }
        if (r == Staging.FULL) {
            return false;
        }
        if (r == Staging.OFF) {
            if (stage.capacity() < n * 4) {
                stage = Gpu.bytes(Integer.highestOneBit(n * 4 - 1) << 1);
            }
            stage.clear();
            stage.asIntBuffer().put(words, 0, n);
            stage.limit(n * 4);
            GL15.glBindBuffer(Gpu.ARRAY, vertBuf);
            GL15.glBufferSubData(Gpu.ARRAY, (long) page * PAGE_BYTES, stage);
        }
        pages(page, quadCount, ox, oy, oz);
        return true;
    }

    long maxBytes() {
        return maxBytes;
    }

    void pages(int page, int quadCount, int ox, int oy, int oz) {
        final int np = (quadCount + PAGE_QUADS - 1) / PAGE_QUADS;
        if (pageStage.capacity() < np * 4) {
            pageStage = Gpu.ints(Integer.highestOneBit(np * 4 - 1) << 1);
        }
        pageStage.clear();
        for (int i = 0; i < np; i++) {
            pageStage.put(ox).put(oy).put(oz).put(0);
        }
        pageStage.flip();
        if (staging != null && GpuCopy.available()) {
            final long at = staging.reserve(null, 0, pageStage, np * 4);
            if (at >= 0L) {
                queue(1, staging.buffer(), (int) (at >> 2), page * 4, np * 4);
                return;
            }
        }
        GL15.glBindBuffer(Gpu.ARRAY, pageBuf);
        GL15.glBufferSubData(Gpu.ARRAY, (long) page * 16, pageStage);
        GL15.glBindBuffer(Gpu.ARRAY, 0);
    }

    private int jobsN;
    private int[] jobs = new int[5 * 256];
    private final IntBuffer jobStage = Gpu.ints(4 * 4096);

    private void queue(int dstKind, int srcBuf, int srcWord, int dstWord, int words) {
        if (words <= 0) {
            return;
        }
        if ((jobsN + 1) * 5 > jobs.length) {
            jobs = java.util.Arrays.copyOf(jobs, jobs.length * 2);
        }
        final int o = jobsN * 5;
        jobs[o] = dstKind;
        jobs[o + 1] = srcBuf;
        jobs[o + 2] = srcWord;
        jobs[o + 3] = dstWord;
        jobs[o + 4] = words;
        jobsN++;
    }

    void flushCopies() {
        if (jobsN == 0) {
            return;
        }
        final int n = jobsN;
        jobsN = 0;
        try {
            for (int kind = 0; kind < 2; kind++) {
                for (; ; ) {
                    int src = 0;
                    for (int i = 0; i < n; i++) {
                        if (jobs[i * 5] == kind && jobs[i * 5 + 4] > 0) {
                            src = jobs[i * 5 + 1];
                            break;
                        }
                    }
                    if (src == 0) {
                        break;
                    }
                    jobStage.clear();
                    int m = 0;
                    for (int i = 0; i < n && m < 4096; i++) {
                        final int o = i * 5;
                        if (jobs[o] == kind && jobs[o + 1] == src && jobs[o + 4] > 0) {
                            jobStage.put(jobs[o + 2]).put(jobs[o + 3]).put(jobs[o + 4]).put(0);
                            jobs[o + 4] = 0;
                            m++;
                        }
                    }
                    jobStage.flip();
                    GpuCopy.dispatch(src, kind == 0 ? vertBuf : pageBuf, jobStage, m);
                }
            }
            dev.apex.gl.Brk.barrier(0x1 | 0x8 | 0x20 | 0x200 | 0x2000);
        } catch (Throwable t) {
            GpuCopy.off();
            dev.apex.Apex.LOG.warn(
                    "terrain: arena copy by compute failed ({}); buffer copies from now on",
                    t.toString());
        }
    }

    void bind() {
        GL13.glActiveTexture(33986);
        GL11.glBindTexture(Gpu.TEXTURE_BUFFER, vertTex);
        GL13.glActiveTexture(33987);
        GL11.glBindTexture(Gpu.TEXTURE_BUFFER, pageTex);
        GL13.glActiveTexture(33984);
    }

    void delete() {
        if (staging != null) staging.delete();
        for (final long[] r : retired) {
            dev.apex.gl.Del.buffer((int) r[0]);
            dev.apex.gl.Del.buffer((int) r[1]);
            dev.apex.gl.Del.texture((int) r[2]);
            dev.apex.gl.Del.texture((int) r[3]);
        }
        retired.clear();
        dev.apex.gl.Del.buffer(vertBuf);
        dev.apex.gl.Del.buffer(pageBuf);
        dev.apex.gl.Del.texture(vertTex);
        dev.apex.gl.Del.texture(pageTex);
    }
}
