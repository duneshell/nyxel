package dev.apex.misc;

import dev.apex.Apex;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

public final class ClassPreload {
    private ClassPreload() {}

    private static final java.util.Set<Path> OTHER = new java.util.HashSet<>();
    private static final String[] GAME_SKIP = {
        "net/minecraft/server/", "net/minecraft/realms/", "net/minecraft/datafixer/"
    };
    private static final String[] LIBRARY = {
        "it.unimi.dsi.fastutil.longs.LongSets",
        "it.unimi.dsi.fastutil.longs.LongOpenHashSet",
        "it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap",
        "it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap",
        "io.netty.util.internal.PlatformDependent",
        "io.netty.buffer.Unpooled",
        "io.netty.util.Recycler",
        "io.netty.buffer.AdaptivePoolingAllocator",
        "io.netty.buffer.PooledByteBufAllocator"
    };

    public static void start() {
        final Thread t = new Thread(ClassPreload::run, "Apex-ClassPreload");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void run() {
        try {
            boolean settled = false;
            final ClassLoader cl = Apex.class.getClassLoader();
            packets();
            for (String name : LIBRARY) {
                try {
                    Class.forName(name, true, cl);
                } catch (Throwable ignored) {
                }
            }
            final List<String> names = new ArrayList<>();
            for (Path root : roots()) {
                collect(root, names);
            }
            final List<String> first = new ArrayList<>(), rest = new ArrayList<>();
            for (String n : names) {
                (n.startsWith("dev.apex.") ? first : rest).add(n);
            }
            names.clear();
            names.addAll(first);
            names.addAll(rest);
            long joined = 0L;
            for (int w = 0; w < 1200 && !settled; w++) {
                final net.minecraft.client.Minecraft m0 =
                        net.minecraft.client.Minecraft.getInstance();
                if (m0 != null && m0.screen != null) {
                    settled = true;
                    Thread.sleep(1200);
                } else {
                    Thread.sleep(50);
                }
            }
            for (int i = 0; i < names.size(); i++) {
                if (!settled) {
                    final net.minecraft.client.Minecraft m0 =
                            net.minecraft.client.Minecraft.getInstance();
                    if (m0 != null && m0.screen != null) {
                        settled = true;
                        Thread.sleep(1200);
                    }
                }
                final net.minecraft.client.Minecraft m =
                        net.minecraft.client.Minecraft.getInstance();
                if (m != null && m.world != null) {
                    if (joined == 0L) {
                        joined = System.nanoTime();
                    }
                    while (System.nanoTime() - joined < 12_000_000_000L) {
                        Thread.sleep(100);
                    }
                }
                final long c0 = System.nanoTime();
                try {
                    Class.forName(names.get(i), false, cl);
                } catch (Throwable e) {
                }
                final long took = System.nanoTime() - c0;
                if (took > 200_000L) {
                    Thread.sleep(Math.min(6L, 2 * took / 1_000_000L));
                } else if ((i & 15) == 15) {
                    Thread.sleep(3);
                }
            }
            try {
                dev.apex.terrain.IndexedPre.prewarm();
            } catch (Throwable ignored) {
            }
            for (String n : names) {
                if (n.startsWith("net.minecraft.client.render.block.entity.") && !n.contains("$")) {
                    try {
                        Class.forName(n, true, cl);
                    } catch (Throwable ignored) {
                    }
                }
            }
            for (String name :
                    new String[] {
                        "net.minecraft.entity.FishingBobberEntity",
                        "net.minecraft.entity.ItemEntity",
                        "net.minecraft.entity.living.ArmorStandEntity",
                        "net.minecraft.entity.living.mob.hostile.WitherEntity"
                    }) {
                try {
                    Class.forName(name, true, cl);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Apex.LOG.warn("class preload stopped: {}", t.toString());
        }
    }

    private static int packets() {
        int n = 0;
        final java.util.ArrayDeque<Class<?>> q = new java.util.ArrayDeque<>();
        q.add(net.minecraft.client.network.handler.ClientPlayNetworkHandler.class);
        final java.util.Set<Class<?>> seen = new java.util.HashSet<>();
        while (!q.isEmpty() && n < 1500) {
            final Class<?> c = q.poll();
            if (!seen.add(c)) {
                continue;
            }
            try {
                for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                    for (Class<?> a : m.getParameterTypes()) {
                        if (a.getName().startsWith("net.minecraft.") && seen.add(a)) {
                            n++;
                            if (c
                                    == net.minecraft.client.network.handler.ClientPlayNetworkHandler
                                            .class) {
                                q.add(a);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    private static List<Path> roots() throws Exception {
        final List<Path> out = new ArrayList<>();
        final Class<?> fl = Class.forName("net.fabricmc.loader.api.FabricLoader");
        final Object inst = fl.getMethod("getInstance").invoke(null);
        final Collection<Object> mods =
                (Collection<Object>) fl.getMethod("getAllMods").invoke(inst);
        final Class<?> mc = Class.forName("net.fabricmc.loader.api.ModContainer");
        final Class<?> mm = Class.forName("net.fabricmc.loader.api.metadata.ModMetadata");
        for (Object m : mods) {
            final Object meta = mc.getMethod("getMetadata").invoke(m);
            final String id = String.valueOf(mm.getMethod("getId").invoke(meta));
            final boolean want = id.equals("minecraft") || id.equals("nyxel");
            if (!want
                    && (id.equals("fabricloader")
                            || id.startsWith("fabric-")
                            || id.equals("java"))) {
                continue;
            }
            final List<Path> rs = new ArrayList<>();
            try {
                rs.addAll((List<Path>) mc.getMethod("getRootPaths").invoke(m));
            } catch (NoSuchMethodException e) {
                rs.add((Path) mc.getMethod("getRootPath").invoke(m));
            }
            if (!want) {
                OTHER.addAll(rs);
            }
            out.addAll(rs);
        }
        return out;
    }

    private static void collect(Path root, List<String> names) {
        try (Stream<Path> s = Files.walk(root)) {
            s.forEach(
                    p -> {
                        final String f = p.toString();
                        if (!f.endsWith(".class")
                                || f.contains("/mixin/")
                                || f.contains("/mixins/")
                                || f.contains("module-info")
                                || f.endsWith("Mixin.class")
                                || f.contains("Accessor")) {
                            return;
                        }
                        String rel = root.relativize(p).toString().replace('\\', '/');
                        if (OTHER.contains(root) && !rel.toLowerCase().contains("glint")) {
                            return;
                        }
                        if (rel.startsWith("net/minecraft/")) {
                            for (String skip : GAME_SKIP) {
                                if (rel.startsWith(skip)) {
                                    return;
                                }
                            }
                        }
                        names.add(rel.substring(0, rel.length() - 6).replace('/', '.'));
                    });
        } catch (Throwable ignored) {
        }
    }
}
