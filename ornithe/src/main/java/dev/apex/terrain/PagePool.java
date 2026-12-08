package dev.apex.terrain;

import java.util.ArrayList;
import java.util.function.LongPredicate;

/**
 * Arena page bookkeeping: free extents plus pages held back until the GPU is done with them. Not
 * GL.
 */
final class PagePool {
    final Extents free;
    private final ArrayList<long[]> limbo = new ArrayList<>();

    PagePool(int pages) {
        free = new Extents(pages);
    }

    /** Page whose copy may still be queued or in flight: reusable only after {@link #reap}. */
    void hold(int page, int pages, int frame, long fence) {
        limbo.add(new long[] {page, pages, frame, fence});
    }

    /** Page nothing was ever queued for: reusable at once. */
    void drop(int page, int pages) {
        free.release(page, pages);
    }

    /** Give a page back: held if a copy into it was queued ({@code written}), else free at once. */
    void abandon(int page, int pages, boolean written, int frame, long fence) {
        if (written) {
            hold(page, pages, frame, fence);
        } else {
            drop(page, pages);
        }
    }

    void reap(int frame, int limboFrames, LongPredicate fencePassed) {
        for (int i = limbo.size() - 1; i >= 0; i--) {
            final long[] l = limbo.get(i);
            if (frame - l[2] >= limboFrames && (l[3] == 0L || fencePassed.test(l[3]))) {
                free.release((int) l[0], (int) l[1]);
                limbo.remove(i);
            }
        }
    }

    int heldPages() {
        int n = 0;
        for (final long[] l : limbo) {
            n += (int) l[1];
        }
        return n;
    }
}
