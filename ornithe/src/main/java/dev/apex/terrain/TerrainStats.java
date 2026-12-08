package dev.apex.terrain;

import dev.apex.Apex;

/**
 * {@code /nyxelstats}: counts what the terrain submits and logs a line every 10 s, to tell a
 * vertex-bound GPU from a fill-bound one. Off: one boolean test per draw.
 */
public final class TerrainStats {
    private TerrainStats() {}

    private static boolean on;
    private static long frames, lastNs, draws, commands, indices;

    /** True when the line was this command. */
    public static boolean command(String s) {
        if (!s.equalsIgnoreCase("/nyxelstats")) {
            return false;
        }
        on = !on;
        draws = commands = indices = frames = 0L;
        lastNs = System.nanoTime();
        Apex.LOG.info("terrain stats: {}", on ? "on" : "off");
        return true;
    }

    /** Per indirect draw: commands submitted, and the triangle-index upper bound before culling. */
    static void count(int commandCount, long indexBound) {
        if (on) {
            draws++;
            commands += commandCount;
            indices += indexBound;
        }
    }

    /** Once per presented frame. */
    public static void frame() {
        if (!on) {
            return;
        }
        final long now = System.nanoTime();
        if (++frames < 100 || now - lastNs < 10_000_000_000L) {
            return;
        }
        final double f = frames;
        Apex.LOG.info(
                String.format(
                        "terrain per frame: %.1f draws, %.0f commands, %.0f k triangles before culling (%.0f fps over %.1f s)",
                        draws / f,
                        commands / f,
                        indices / 3.0 / f / 1000.0,
                        f * 1e9 / (now - lastNs),
                        (now - lastNs) / 1e9));
        draws = commands = indices = frames = 0L;
        lastNs = now;
    }
}
