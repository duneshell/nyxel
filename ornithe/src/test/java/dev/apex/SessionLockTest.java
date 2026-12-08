package dev.apex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionLockTest {
    @TempDir Path dir;

    @AfterEach
    void reset() {
        System.clearProperty("nyxel.off");
    }

    @Test
    void firstLaunchAndCleanExitRollBackNothing() {
        final Path lock = dir.resolve("config/nyxel-session.lock");
        assertTrue(SessionLock.begin(lock, Apex.BUILD).isEmpty());
        assertTrue(Files.exists(lock));
        SessionLock.end(lock);
        assertFalse(Files.exists(lock));
        assertTrue(SessionLock.begin(lock, Apex.BUILD).isEmpty());
    }

    @Test
    void aLeftoverLockDisablesTheFeaturesOfThisBuild() {
        final Path lock = dir.resolve("nyxel-session.lock");
        SessionLock.begin(lock, Apex.BUILD);
        final List<Feature> off = SessionLock.begin(lock, Apex.BUILD);
        assertEquals(List.of(Feature.values()), off);
        assertFalse(Feature.TERRAIN.live());
        assertTrue(Feature.TERRAIN.status().contains("crashed"));
    }

    @Test
    void featuresOfAnotherBuildStayOn() {
        final Path lock = dir.resolve("nyxel-session.lock");
        SessionLock.begin(lock, "other");
        assertTrue(SessionLock.begin(lock, "other").isEmpty());
    }

    @Test
    void anUnreadableLockCountsAsACrash() throws IOException {
        final Path lock = dir.resolve("nyxel-session.lock");
        Files.createDirectory(lock);
        assertFalse(SessionLock.begin(lock, Apex.BUILD).isEmpty());
    }

    @Test
    void theOffPropertyNamesFeaturesInAnyCase() {
        assertTrue(Feature.offByProperty("terrain, Legion", Feature.LEGION));
        assertFalse(Feature.offByProperty("terrain", Feature.CULL));
    }
}
