package dev.apex;

public final class ApexConfig {
    public static final int cullMaxDistance = 96;
    public static final int cullMinDistance = 4;
    public static final int cullIntervalMs = 8;
    public static final int cullBudgetMicros = 5000;
    public static final int cullHysteresis = 2;
    public static final double cullMaxSize = 8.0;
    public static final int particleMaxDistance = 48;
    public static final int hudHoldFps = 60;
    public static final double loadLevel1Ms = 6.0;
    public static final double loadLevel2Ms = 9.0;
    public static final double refreshHz = 0.0;
    public static final int latchMicros = 2000;
    public static final int gateDepth = 3;
    public static boolean shadowBatch = true;
    public static final double packetBudgetMs = 3.0;
    public static final int fireworkBudgetMicros = 6000;
    public static final int animBudgetMicros = 1200;
    public static final int spinMicros = 300;
    public static final int minimizedFps = 4;
    public static boolean hitchless = true,
            hitchlessFrameGen = true,
            smooth = true,
            gpuMesh = true,
            entityLegion = true,
            dynamicFov = true,
            hurtCamera = true,
            cloudsRender = true,
            skyRender = true,
            weatherRender = true,
            animAll = true,
            particlesAll = true,
            netLerp = true,
            netGraph = false;
    public static final String[] KEYS = {
        "hitchless",
        "hitchlessFrameGen",
        "smooth",
        "gpuMesh",
        "entityLegion",
        "dynamicFov",
        "hurtCamera",
        "cloudsRender",
        "skyRender",
        "weatherRender",
        "animAll",
        "particlesAll",
        "netLerp",
        "netGraph"
    };
    private static final String[] PROPS = {
        "frame.hitchless",
        "frame.hitchlessFrameGen",
        "pacer.superSmooth",
        "terrain.gpuMesh",
        "entity.legion",
        "camera.dynamicFov",
        "camera.hurtCamera",
        "sky.clouds",
        "sky.render",
        "sky.weather",
        "animations.all",
        "particles.all",
        "entity.netLerp",
        "hud.netGraph"
    };
    public static final String[] LABELS = {
        "Hitchless (restart)",
        "Frame generation",
        "Precise timing",
        "GPU meshing",
        "GPU entities",
        "Dynamic FOV",
        "Hurt camera",
        "Clouds",
        "Sky",
        "Weather",
        "Texture animations",
        "Particles",
        "Network smoothing",
        "Net graph"
    };
    private static final java.io.File FILE = new java.io.File("config/nyxel.properties");

    static {
        final java.util.Properties p = new java.util.Properties();
        if (FILE.isFile()) {
            try (java.io.InputStream in = new java.io.FileInputStream(FILE)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        for (int i = 0; i < KEYS.length; i++) {
            final String v = p.getProperty(PROPS[i]);
            if (v != null) {
                set(i, Boolean.parseBoolean(v.trim()));
            }
        }
    }

    static {
        hitchless &= Feature.HITCHLESS.live();
        hitchlessFrameGen &= Feature.HITCHLESS.live();
        gpuMesh &= Feature.TERRAIN.live();
        entityLegion &= Feature.LEGION.live();
        netLerp &= Feature.NET_LERP.live();
    }

    private static void set(int i, boolean v) {
        try {
            ApexConfig.class.getField(KEYS[i]).setBoolean(null, v);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    public static boolean get(int i) {
        try {
            return ApexConfig.class.getField(KEYS[i]).getBoolean(null);
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }

    public static void toggle(int i) {
        final boolean v = !get(i);
        set(i, v);
        dev.apex.terrain.Terrain.gpuMesh = gpuMesh;
    }

    public static void save() {
        final java.util.Properties p = new java.util.Properties();
        if (FILE.isFile()) {
            try (java.io.InputStream in = new java.io.FileInputStream(FILE)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        for (int i = 0; i < KEYS.length; i++) {
            p.setProperty(PROPS[i], String.valueOf(get(i)));
        }
        try {
            FILE.getParentFile().mkdirs();
            try (java.io.OutputStream out = new java.io.FileOutputStream(FILE)) {
                p.store(out, "Nyxel");
            }
        } catch (Exception ignored) {
        }
    }
}
