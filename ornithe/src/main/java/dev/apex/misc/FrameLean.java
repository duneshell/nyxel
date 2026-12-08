package dev.apex.misc;

public final class FrameLean {
    private FrameLean() {}

    private static int calls;

    public static void clearStale() {
        for (int i = 0; i < 16 && org.lwjgl.opengl.GL11.glGetError() != 0; i++) {}
    }

    private static boolean armed;
    private static int sources;
    public static volatile int errors;

    public static void poll(String where) {
        final int e = org.lwjgl.opengl.GL11.glGetError();
        if (e == 0) {
            return;
        }
        final String name =
                e == 0x500
                        ? "Invalid enum"
                        : e == 0x501
                                ? "Invalid value"
                                : e == 0x502
                                        ? "Invalid operation"
                                        : e == 0x505
                                                ? "Out of memory"
                                                : e == 0x506
                                                        ? "Invalid framebuffer operation"
                                                        : "Unknown";
        dev.apex.Apex.LOG.error("########## GL ERROR ##########");
        dev.apex.Apex.LOG.error("@ {}", where);
        dev.apex.Apex.LOG.error("{}: {}", e, name);
        if (!armed) {
            armed = true;
            arm();
        }
    }

    private static void arm() {
        try {
            final Class<?> cbI = Class.forName("org.lwjgl.opengl.GLDebugMessageCallbackI");
            final Class<?> cbC = Class.forName("org.lwjgl.opengl.GLDebugMessageCallback");
            final java.lang.reflect.Method getMessage =
                    cbC.getMethod("getMessage", int.class, long.class);
            final Object handler =
                    java.lang.reflect.Proxy.newProxyInstance(
                            cbI.getClassLoader(),
                            new Class<?>[] {cbI},
                            (p, m, a) -> {
                                if ("invoke".equals(m.getName()) && a != null && a.length == 7) {
                                    final int type = (Integer) a[1];
                                    if (type == 0x824C) {
                                        errors++;
                                        if (sources < 5) {
                                            final String msg =
                                                    (String) getMessage.invoke(null, a[4], a[5]);
                                            sources++;
                                            dev.apex.Apex.LOG.warn(
                                                    "GL error, as the driver reports it: {}",
                                                    msg,
                                                    new Throwable("the call that made it"));
                                            if (sources == 5) {
                                                org.lwjgl.opengl.GL11.glDisable(0x92E0);
                                            }
                                        }
                                    }
                                    return null;
                                }
                                if (m.isDefault()) {
                                    return java.lang.reflect.InvocationHandler.invokeDefault(
                                            p, m, a);
                                }
                                if ("hashCode".equals(m.getName())) {
                                    return System.identityHashCode(p);
                                }
                                if ("equals".equals(m.getName())) {
                                    return p == a[0];
                                }
                                if ("toString".equals(m.getName())) {
                                    return "Nyxel GL error finder";
                                }
                                return null;
                            });
            final Object cb = cbC.getMethod("create", cbI).invoke(null, handler);
            Class.forName("org.lwjgl.opengl.GL43C")
                    .getMethod("glDebugMessageCallback", cbI, long.class)
                    .invoke(null, cb, 0L);
            org.lwjgl.opengl.GL11.glEnable(0x92E0);
            org.lwjgl.opengl.GL11.glEnable(0x8242);
        } catch (Throwable t) {
        }
    }

    public static boolean skipErrorPoll() {
        return ++calls > 2000;
    }
}
