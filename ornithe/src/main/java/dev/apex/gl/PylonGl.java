package dev.apex.gl;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class PylonGl {
    private static final Logger LOG = Logger.getLogger("nyxel");
    private static Surface surface;
    private static Field surfaceField;

    private PylonGl() {}

    public static Surface surface(Object display) {
        try {
            if (surfaceField == null) {
                surfaceField = display.getClass().getDeclaredField("surface");
                surfaceField.setAccessible(true);
            }
            final Object s = surfaceField.get(display);
            if (surface == null && s != null) {
                surface = new Reflected(s);
            }
            return surface;
        } catch (Throwable t) {
            LOG.log(Level.WARNING, "GL thread: Pylon's display surface is not reachable", t);
            return null;
        }
    }

    private static final class Reflected implements Surface {
        private final Object target;
        private final MethodHandle make, release, swap, vsync;
        private final MethodHandle getCaps, setCaps;

        Reflected(Object target) throws Exception {
            this.target = target;
            final MethodHandles.Lookup l = MethodHandles.publicLookup();
            final Class<?> c = target.getClass();
            make = l.unreflect(c.getMethod("makeCurrent"));
            release = l.unreflect(c.getMethod("releaseCurrent"));
            swap = l.unreflect(c.getMethod("swapBuffers"));
            vsync = l.unreflect(c.getMethod("setVSyncEnabled", boolean.class));
            final Class<?> gl = Class.forName("org.lwjgl.opengl.GL");
            final Class<?> caps = Class.forName("org.lwjgl.opengl.GLCapabilities");
            getCaps = l.unreflect(gl.getMethod("getCapabilities"));
            setCaps = l.unreflect(gl.getMethod("setCapabilities", caps));
        }

        @Override
        public void makeCurrent() {
            try {
                make.invoke(target);
            } catch (Throwable t) {
                throw sneak(t);
            }
        }

        @Override
        public void releaseCurrent() {
            try {
                release.invoke(target);
            } catch (Throwable t) {
                throw sneak(t);
            }
        }

        @Override
        public void handOffCurrent() {
            try {
                final Object caps = getCaps.invoke();
                release.invoke(target);
                setCaps.invoke(caps);
            } catch (Throwable t) {
                throw sneak(t);
            }
        }

        @Override
        public void swapBuffers() {
            try {
                swap.invoke(target);
            } catch (Throwable t) {
                throw sneak(t);
            }
        }

        @Override
        public void setVSyncEnabled(boolean enabled) {
            try {
                vsync.invoke(target, enabled);
            } catch (Throwable t) {
                throw sneak(t);
            }
        }

        @Override
        public Runnable[] hiddenBinding() {
            try {
                final Class<?> c = target.getClass();
                final Field cf = c.getDeclaredField("context");
                cf.setAccessible(true);
                final long ctx = cf.getLong(target);
                if (ctx == 0L) {
                    return null;
                }
                final Class<?> sdl = Class.forName("org.lwjgl.sdl.SDLVideo");
                installEventFilter(sdl);
                long flags =
                        sdl.getField("SDL_WINDOW_OPENGL").getLong(null)
                                | sdl.getField("SDL_WINDOW_HIDDEN").getLong(null);
                for (String extra :
                        new String[] {
                            "SDL_WINDOW_NOT_FOCUSABLE",
                            "SDL_WINDOW_UTILITY",
                            "SDL_WINDOW_BORDERLESS"
                        }) {
                    try {
                        flags |= sdl.getField(extra).getLong(null);
                    } catch (Throwable ignored) {
                    }
                }
                java.lang.reflect.Method createW = null;
                for (java.lang.reflect.Method m : sdl.getMethods()) {
                    final Class<?>[] p = m.getParameterTypes();
                    if (m.getName().equals("SDL_CreateWindow")
                            && p.length == 4
                            && p[0] == CharSequence.class) {
                        createW = m;
                        break;
                    }
                }
                if (createW == null) {
                    return null;
                }
                final long hidden =
                        ((Number) createW.invoke(null, "Nyxel", 16, 16, flags)).longValue();
                if (hidden == 0L) {
                    return null;
                }
                try {
                    sdl.getMethod("SDL_SetWindowPosition", long.class, int.class, int.class)
                            .invoke(null, hidden, -32000, -32000);
                } catch (Throwable ignored) {
                }
                final java.lang.reflect.Method make =
                        sdl.getMethod("SDL_GL_MakeCurrent", long.class, long.class);
                final Object caps = getCaps.invoke();
                return new Runnable[] {
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                if (!(Boolean) make.invoke(null, hidden, ctx)) {
                                    throw new IllegalStateException(
                                            "SDL_GL_MakeCurrent on the hidden window failed");
                                }
                                setCaps.invoke(caps);
                            } catch (Throwable t) {
                                throw sneak(t);
                            }
                        }
                    },
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                make.invoke(null, hidden, 0L);
                            } catch (Throwable t) {
                                throw sneak(t);
                            }
                        }
                    }
                };
            } catch (Throwable t) {
                return null;
            }
        }

        private static Object filterCallback;
        private static volatile int mainWindowId;

        private void installEventFilter(Class<?> sdlVideo) {
            if (filterCallback != null) {
                return;
            }
            try {
                final Field wf = target.getClass().getDeclaredField("window");
                wf.setAccessible(true);
                final long window = wf.getLong(target);
                mainWindowId =
                        (Integer)
                                sdlVideo.getMethod("SDL_GetWindowID", long.class)
                                        .invoke(null, window);
                if (mainWindowId == 0) {
                    return;
                }
                final Class<?> fi = Class.forName("org.lwjgl.sdl.SDL_EventFilterI");
                final Class<?> fc = Class.forName("org.lwjgl.sdl.SDL_EventFilter");
                final MethodHandle getInt =
                        MethodHandles.publicLookup()
                                .findStatic(
                                        Class.forName("org.lwjgl.system.MemoryUtil"),
                                        "memGetInt",
                                        java.lang.invoke.MethodType.methodType(
                                                int.class, long.class));
                final Object impl =
                        java.lang.reflect.Proxy.newProxyInstance(
                                fi.getClassLoader(),
                                new Class<?>[] {fi},
                                (proxy, m, args) -> {
                                    if (m.getName().equals("invoke")
                                            && args != null
                                            && args.length == 2) {
                                        final long ev = (Long) args[1];
                                        if (ev == 0L) {
                                            return Boolean.TRUE;
                                        }
                                        final int type = (int) getInt.invokeExact(ev);
                                        if (type >= 0x200 && type < 0x500) {
                                            final int id = (int) getInt.invokeExact(ev + 16L);
                                            if (id != 0 && id != mainWindowId) {
                                                return Boolean.FALSE;
                                            }
                                        }
                                        return Boolean.TRUE;
                                    }
                                    if (m.isDefault()) {
                                        return java.lang.reflect.InvocationHandler.invokeDefault(
                                                proxy, m, args);
                                    }
                                    if (m.getName().equals("hashCode")) {
                                        return System.identityHashCode(proxy);
                                    }
                                    if (m.getName().equals("equals")) {
                                        return proxy == args[0];
                                    }
                                    if (m.getName().equals("toString")) {
                                        return "Nyxel window event filter";
                                    }
                                    return null;
                                });
                filterCallback = fc.getMethod("create", fi).invoke(null, impl);
                final Class<?> events = Class.forName("org.lwjgl.sdl.SDLEvents");
                events.getMethod("SDL_SetEventFilter", fi, long.class)
                        .invoke(null, filterCallback, 0L);
            } catch (Throwable t) {
                LOG.log(Level.WARNING, "Hidden window: SDL event filter could not be installed", t);
            }
        }

        @Override
        public long x11Window() {
            try {
                final Field wf = target.getClass().getDeclaredField("window");
                wf.setAccessible(true);
                final long w = wf.getLong(target);
                final int props =
                        (Integer)
                                Class.forName("org.lwjgl.sdl.SDLVideo")
                                        .getMethod("SDL_GetWindowProperties", long.class)
                                        .invoke(null, w);
                return (Long)
                        Class.forName("org.lwjgl.sdl.SDLProperties")
                                .getMethod(
                                        "SDL_GetNumberProperty",
                                        int.class,
                                        CharSequence.class,
                                        long.class)
                                .invoke(null, props, "SDL.window.x11.window", 0L);
            } catch (Throwable t) {
                return 0L;
            }
        }

        @Override
        public Runnable[] sharedContext() {
            try {
                final Class<?> c = target.getClass();
                final Field wf = c.getDeclaredField("window");
                wf.setAccessible(true);
                final long window = wf.getLong(target);
                final Class<?> sdl = Class.forName("org.lwjgl.sdl.SDLVideo");
                final int share = sdl.getField("SDL_GL_SHARE_WITH_CURRENT_CONTEXT").getInt(null);
                final java.lang.reflect.Method setAttr =
                        sdl.getMethod("SDL_GL_SetAttribute", int.class, int.class);
                final java.lang.reflect.Method create =
                        sdl.getMethod("SDL_GL_CreateContext", long.class);
                final java.lang.reflect.Method make =
                        sdl.getMethod("SDL_GL_MakeCurrent", long.class, long.class);
                setAttr.invoke(null, share, 1);
                final long ctx;
                try {
                    ctx = (Long) create.invoke(null, window);
                } finally {
                    setAttr.invoke(null, share, 0);
                }
                if (ctx == 0L) {
                    return null;
                }
                final Object caps = getCaps.invoke();
                return new Runnable[] {
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                make.invoke(null, window, ctx);
                                setCaps.invoke(caps);
                            } catch (Throwable t) {
                                throw sneak(t);
                            }
                        }
                    },
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                make.invoke(null, window, 0L);
                            } catch (Throwable t) {
                                throw sneak(t);
                            }
                        }
                    }
                };
            } catch (Throwable t) {
                LOG.log(Level.WARNING, "GL upload thread: no shared context", t);
                return null;
            }
        }

        private static RuntimeException sneak(Throwable t) {
            if (t instanceof RuntimeException) {
                return (RuntimeException) t;
            }
            if (t instanceof Error) {
                throw (Error) t;
            }
            return new IllegalStateException(t);
        }
    }
}
