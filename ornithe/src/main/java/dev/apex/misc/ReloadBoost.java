package dev.apex.misc;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;

public final class ReloadBoost {
    private ReloadBoost() {}

    private static final long BUDGET_PIXELS = 48L << 20;
    private static ExecutorService pool;
    private static final List<Future<?>> MIPS = new ArrayList<>();

    private static synchronized ExecutorService pool() {
        if (pool == null) {
            final int n = Math.max(2, Runtime.getRuntime().availableProcessors());
            pool =
                    Executors.newFixedThreadPool(
                            n,
                            r -> {
                                final Thread t = new Thread(r, "Apex-Reload");
                                t.setDaemon(true);
                                return t;
                            });
        }
        return pool;
    }

    public static void prefetch(List<Identifier> ids, ResourceManager rm) {
        if (ids.size() < 4) {
            return;
        }
        final AtomicLong budget = new AtomicLong(BUDGET_PIXELS);
        final List<Callable<Object>> jobs = new ArrayList<>(ids.size());
        for (final Identifier id : ids) {
            jobs.add(
                    () -> {
                        if (budget.get() <= 0L) {
                            return null;
                        }
                        try (InputStream in = rm.getResource(id).asStream()) {
                            final BufferedImage img = TexturePredecode.decode(in);
                            if (img != null) {
                                final long px = (long) img.getWidth() * img.getHeight();
                                if (budget.addAndGet(-px) >= 0L) {
                                    TexturePredecode.put(id.toString(), img);
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                        return null;
                    });
        }
        try {
            pool().invokeAll(jobs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static void mip(net.minecraft.client.render.texture.TextureAtlasSprite s, int level) {
        MIPS.add(
                pool().submit(
                                () -> {
                                    s.applyMipmaps(level);
                                    return null;
                                }));
    }

    public static void awaitMips() {
        RuntimeException failure = null;
        for (Future<?> f : MIPS) {
            try {
                f.get();
            } catch (Throwable t) {
                if (failure == null) {
                    failure =
                            new RuntimeException(
                                    "Applying mipmap", t.getCause() != null ? t.getCause() : t);
                }
            }
        }
        MIPS.clear();
        if (failure != null) {
            throw failure;
        }
    }
}
