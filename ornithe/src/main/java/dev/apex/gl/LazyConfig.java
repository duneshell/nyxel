package dev.apex.gl;

public final class LazyConfig {
    private LazyConfig() {}

    private static volatile Boolean onCache;

    public static boolean enabled() {
        Boolean c = onCache;
        if (c == null) {
            boolean on = true;
            final String prop = System.getProperty("nyxel.lazystate");
            if (prop != null) {
                on = "true".equalsIgnoreCase(prop.trim());
            } else {
                final java.io.File f = new java.io.File("config/nyxel.properties");
                if (f.isFile()) {
                    final java.util.Properties p = new java.util.Properties();
                    try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                        p.load(in);
                        on =
                                !"false"
                                        .equalsIgnoreCase(
                                                p.getProperty("gl.lazyState", "true").trim());
                    } catch (Exception ignored) {
                    }
                }
            }
            onCache = c = on;
        }
        return c;
    }
}
