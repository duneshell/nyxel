package dev.apex;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Crash rollback. At launch a lock file lists the live features; a clean shutdown deletes it. A
 * lock that is still there at the next launch means the last session did not exit cleanly: the
 * features whose {@link Feature#since} is the current build are off for that launch (the launch
 * after a clean exit has them on again). An unreadable lock counts as a crash. Thread: game thread
 * at startup.
 */
public final class SessionLock {
    private SessionLock() {}

    private static volatile Path current;
    private static volatile boolean crashed;

    /**
     * Reads the lock, disables the features a crash puts off, writes a new lock. Returns the
     * features disabled (empty after a clean exit).
     */
    public static List<Feature> begin(Path lock, String build) {
        current = lock;
        final List<Feature> off = new ArrayList<>();
        if (Files.exists(lock)) {
            for (Feature f : Feature.values()) {
                if (f.since.equals(build)) {
                    f.disableForLaunch();
                    off.add(f);
                }
            }
        }
        final StringBuilder live = new StringBuilder(build);
        for (Feature f : Feature.values()) {
            if (f.live()) {
                live.append('\n').append(f.name());
            }
        }
        try {
            Files.createDirectories(lock.toAbsolutePath().getParent());
            Files.write(lock, live.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            org.apache.logging.log4j.LogManager.getLogger("Nyxel")
                    .warn("session lock not written: {}", e.toString());
        }
        return off;
    }

    /** The game printed a crash report: the lock stays, so the next launch rolls back. */
    public static void crashed() {
        crashed = true;
    }

    /** Called when the window is destroyed; removes the lock unless a crash was reported. */
    public static void endIfClean() {
        if (!crashed && current != null) {
            end(current);
        }
    }

    /** Clean shutdown: the next launch is not treated as after a crash. */
    public static void end(Path lock) {
        try {
            Files.deleteIfExists(lock);
        } catch (IOException e) {
            org.apache.logging.log4j.LogManager.getLogger("Nyxel")
                    .warn("session lock not removed: {}", e.toString());
        }
    }
}
