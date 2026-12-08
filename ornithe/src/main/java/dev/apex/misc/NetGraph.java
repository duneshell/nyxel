package dev.apex.misc;

import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

public final class NetGraph {
    private NetGraph() {}

    private static final String[] LINES = new String[7];
    private static long at;

    public static void draw(Minecraft mc) {
        if (!ApexConfig.netGraph
                || mc.options.debugEnabled
                || mc.options.hideGui
                || mc.player == null) {
            return;
        }
        final long now = System.nanoTime();
        if (now - at > 250_000_000L || LINES[0] == null) {
            at = now;
            final int ping = HitReg.ping();
            HitReg.expire(now);
            LINES[0] =
                    "net  ping "
                            + (ping < 0 ? "-" : ping + " ms")
                            + "  tracked "
                            + NetLerp.tracked();
            LINES[1] =
                    String.format(
                            "packets %.0f ms ± %.0f",
                            NetLerp.gMean * 1000.0, NetLerp.gJit * 1000.0);
            LINES[2] = String.format("corrections %.3f b  %.0f/s", NetLerp.gErr, NetLerp.rate);
            LINES[3] = String.format("interp delay %.0f ms", NetLerp.delay * 1000.0);
            LINES[4] =
                    String.format(
                            "server clock ±%.1f ms  resyncs %.0f", NetClock.err, NetClock.resyncs);
            final int hr = HitReg.percent();
            LINES[5] =
                    hr < 0
                            ? "hit reg -"
                            : String.format(
                                    "hit reg %d%% of %d  confirm %.0f ms",
                                    hr, HitReg.samples(), HitReg.confirmMs);
            final double[] f = FrameStats.stats();
            LINES[6] =
                    String.format(
                            "frame %.2f ms  99%% %.2f ms  input %.1f ms",
                            f[0], f[1], FrameStats.inputMs);
        }
        final int w = new Window(mc).getWidth();
        for (int i = 0; i < LINES.length; i++) {
            mc.textRenderer.drawWithShadow(
                    LINES[i], w - 2 - mc.textRenderer.getWidth(LINES[i]), 2 + i * 10, 0xFFE9EAF0);
        }
    }
}
