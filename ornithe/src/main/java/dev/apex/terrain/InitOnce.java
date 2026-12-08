package dev.apex.terrain;

/**
 * Runs a GL init step once; a failure is final, so the caller can hand the frame back to vanilla.
 * Not GL.
 */
final class InitOnce {
    private boolean failed;
    private Throwable cause;

    /**
     * True if {@code init} succeeded on this call; false once it has failed (it is never retried).
     */
    boolean tryRun(Runnable init) {
        if (failed) {
            return false;
        }
        try {
            init.run();
            return true;
        } catch (Throwable t) {
            failed = true;
            cause = t;
            return false;
        }
    }

    boolean failed() {
        return failed;
    }

    Throwable cause() {
        return cause;
    }
}
