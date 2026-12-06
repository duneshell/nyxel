package dev.apex.gl;

public interface Surface {
    void makeCurrent();

    void releaseCurrent();

    void handOffCurrent();

    void swapBuffers();

    void setVSyncEnabled(boolean enabled);

    default Runnable[] sharedContext() {
        return null;
    }

    default Runnable[] hiddenBinding() {
        return null;
    }

    default long x11Window() {
        return 0L;
    }
}
