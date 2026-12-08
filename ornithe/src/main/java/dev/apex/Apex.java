package dev.apex;

import dev.apex.cull.CullEngine;
import net.fabricmc.api.ClientModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Apex implements ClientModInitializer {
    public static final Logger LOG = LogManager.getLogger("Nyxel");

    public static int tick;
    public static int hudVersion;
    public static volatile Thread clientThread;

    public static final String BUILD = "2026-12-06-322.261-min31";

    public static java.util.List<String> activeFeatures() {
        return java.util.Collections.emptyList();
    }

    @Override
    public void onInitializeClient() {
        final java.nio.file.Path lock = java.nio.file.Paths.get("config", "nyxel-session.lock");
        final java.util.List<Feature> rolledBack = SessionLock.begin(lock, BUILD);
        if (!rolledBack.isEmpty()) {
            LOG.warn(
                    "the last session did not exit cleanly: {} off for this launch",
                    Feature.names(rolledBack));
        }
        for (Feature f : Feature.values()) {
            LOG.info(f.status());
        }
        if (Feature.CULL.live()) {
            CullEngine.I.start();
        }
        dev.apex.misc.SkinFast.warmUp();
        dev.apex.misc.ThreadNice.start();
        dev.apex.misc.GcTune.start();
        dev.apex.misc.ClassPreload.start();
        dev.apex.misc.JitWarm.start();
    }
}
