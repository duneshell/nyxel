package dev.apex.mc;

/**
 * Recovery for a thread-local BufferBuilder whose block model threw between begin and end. Not GL.
 */
final class SafeDraw {
    private SafeDraw() {}

    /** Leaves the builder out of drawing state so the next block on this thread can begin again. */
    static void abort(Runnable end, Runnable clear) {
        try {
            end.run();
        } finally {
            clear.run();
        }
    }
}
