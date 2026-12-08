package dev.apex.ui;

import dev.apex.Apex;
import dev.apex.mc.Renderer;
import dev.apex.terrain.Terrain;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EnderCrystalEntity;
import net.minecraft.entity.Entity;

/**
 * {@code /nyxelbench}: flies a stand-in camera along a fixed path for 30 s (10 s turning on the
 * spot, then 20 s straight at 8 blocks/s, 6 above the start) and logs fps, frame time p50/p99/worst
 * and terrain GPU time, also appended to {@code config/nyxel-bench.txt}, so two builds can be
 * compared on the same scene. Idle cost: one boolean test per frame.
 */
public final class Bench {
    private Bench() {}

    private static final double TURN = 10.0, TOTAL = 30.0, SPEED = 8.0, RISE = 6.0;
    private static final int MAX = 60000;
    private static final float[] FRAME = new float[MAX], GPU = new float[MAX];

    private static boolean active;
    private static long t0, last;
    private static Entity camera, previous;
    private static double sx, sy, sz, yaw0, pitch0;
    private static int n, gpuN;

    /**
     * True when the chat line is one of the measuring commands (it is then not sent to the server).
     */
    public static boolean command(String line) {
        if (line == null) {
            return false;
        }
        final String s = line.trim();
        if (s.equalsIgnoreCase("/nyxelbench")) {
            if (active) {
                stop(true);
            } else {
                start();
            }
            return true;
        }
        if (s.equalsIgnoreCase("/nyxel status")) {
            for (dev.apex.Feature f : dev.apex.Feature.values()) {
                Apex.LOG.info(f.status());
            }
            Apex.LOG.info("driver workarounds: {}", dev.apex.Overdrive.status);
            return true;
        }
        return Shot.command(s)
                || Diff.command(s)
                || Parity.command(s)
                || dev.apex.misc.Scene.command(s)
                || dev.apex.terrain.TerrainStats.command(s)
                || dev.apex.misc.HitchLog.command(s)
                || dev.apex.misc.JoinProbe.command(s);
    }

    public static boolean active() {
        return active;
    }

    private static void start() {
        final Minecraft mc = Minecraft.getInstance();
        final Terrain t = Renderer.terrain();
        if (mc.world == null || mc.player == null || t == null || Shot.busy()) {
            Apex.LOG.info(
                    "bench: needs a loaded world with the terrain engine and no screenshot run");
            return;
        }
        final Entity p = mc.player;
        sx = p.x;
        sy = p.y + p.getEyeHeight();
        sz = p.z;
        yaw0 = p.yaw;
        pitch0 = Math.max(-20.0, Math.min(20.0, p.pitch));
        camera = new EnderCrystalEntity(mc.world);
        previous = mc.getCamera();
        n = 0;
        gpuN = 0;
        t.timing(true);
        mc.setCamera(camera);
        pose(0.0);
        t0 = System.nanoTime();
        last = 0L;
        active = true;
        Apex.LOG.info(
                "bench: started, {} s; terrain GPU timing: {}",
                (int) TOTAL,
                t.gpuTimingAvailable() ? "on" : "not available here");
    }

    private static void pose(double t) {
        double x = sx, y = sy, z = sz;
        final double yaw = t < TURN ? yaw0 + 360.0 * (t / TURN) : yaw0;
        if (t >= TURN) {
            final double d = (t - TURN) * SPEED, r = Math.toRadians(yaw0);
            x -= Math.sin(r) * d;
            z += Math.cos(r) * d;
            y += RISE;
        }
        final Entity c = camera;
        final double ey = y - c.getEyeHeight();
        c.x = c.prevX = c.prevTickX = x;
        c.y = c.prevY = c.prevTickY = ey;
        c.z = c.prevZ = c.prevTickZ = z;
        c.yaw = c.prevYaw = (float) yaw;
        c.pitch = c.prevPitch = (float) pitch0;
    }

    /** Before the buffer swap, where the picture of the frame is still readable. */
    public static void beforeSwap() {
        Shot.frame();
        Diff.frame();
    }

    /** Once per presented frame. */
    public static void frame() {
        dev.apex.misc.Scene.frame();
        if (!active) {
            return;
        }
        final long now = System.nanoTime();
        final Terrain t = Renderer.terrain();
        if (t == null) {
            stop(true);
            return;
        }
        if (last != 0L && n < MAX) {
            FRAME[n++] = (now - last) / 1.0e6F;
            final float g = t.gpuMs();
            if (!Float.isNaN(g) && gpuN < MAX) {
                GPU[gpuN++] = g;
            }
        }
        last = now;
        final double s = (now - t0) / 1.0e9;
        if (s >= TOTAL || n >= MAX) {
            stop(false);
        } else {
            pose(s);
        }
    }

    private static void stop(boolean aborted) {
        active = false;
        final Minecraft mc = Minecraft.getInstance();
        final Terrain t = Renderer.terrain();
        if (mc.player != null) {
            mc.setCamera(previous != null ? previous : mc.player);
        }
        if (t != null) {
            t.timing(false);
        }
        if (aborted || n < 10) {
            Apex.LOG.info("bench: stopped after {} frames, no result", n);
            return;
        }
        final float[] f = Arrays.copyOf(FRAME, n);
        Arrays.sort(f);
        double sum = 0;
        for (final float v : f) {
            sum += v;
        }
        final StringBuilder b =
                new StringBuilder(
                        String.format(
                                "bench build %s: %d frames in %.1f s, %.0f fps, frame ms p50 %.2f p99 %.2f worst %.2f",
                                Apex.BUILD,
                                n,
                                sum / 1000.0,
                                1000.0 * n / sum,
                                f[n / 2],
                                f[Math.min(n - 1, (int) (n * 0.99))],
                                f[n - 1]));
        if (gpuN > 8) {
            final float[] g = Arrays.copyOf(GPU, gpuN);
            Arrays.sort(g);
            double gs = 0;
            for (final float v : g) {
                gs += v;
            }
            b.append(
                    String.format(
                            "\nbench terrain GPU ms: avg %.2f p50 %.2f p99 %.2f (%d frames)",
                            gs / gpuN,
                            g[gpuN / 2],
                            g[Math.min(gpuN - 1, (int) (gpuN * 0.99))],
                            gpuN));
        } else {
            b.append("\nbench terrain GPU ms: not available (needs ARB_query_buffer_object)");
        }
        final String text = b.toString();
        for (final String line : text.split("\n")) {
            Apex.LOG.info(line);
        }
        try (FileWriter w = new FileWriter(new File("config", "nyxel-bench.txt"), true)) {
            w.write(text + "\n\n");
        } catch (IOException e) {
            Apex.LOG.info("bench: could not write config/nyxel-bench.txt ({})", e.toString());
        }
    }
}
