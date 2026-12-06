package dev.apex;

import net.fabricmc.api.ClientModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import dev.apex.cull.CullEngine;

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
        CullEngine.I.start();
        dev.apex.misc.SkinFast.warmUp();
        dev.apex.misc.ThreadNice.start();
        dev.apex.misc.GcTune.start();
        dev.apex.misc.ClassPreload.start();
        dev.apex.misc.JitWarm.start();
    }
}
