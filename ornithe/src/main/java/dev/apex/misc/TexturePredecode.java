package dev.apex.misc;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;

public final class TexturePredecode {
    private TexturePredecode() {}

    private static final File LIST = listFile();

    private static File listFile() {
        final File now = new File("config/nyxel-textures.txt"),
                old = new File("config/apex-textures.txt");
        if (!now.isFile() && old.isFile()) {
            old.renameTo(now);
        }
        return now;
    }

    private static final long MAX_PIXELS = 144L << 20;
    private static final Map<String, BufferedImage> READY = new ConcurrentHashMap<>();
    private static final Set<String> SEEN = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();
    private static volatile long pixels;
    private static volatile int generation;
    private static volatile boolean dirty;
    private static volatile long lastSave;
    private static boolean loadedList;

    public static void begin(String id) {
        CURRENT.set(id);
        if (SEEN.add(id)) {
            dirty = true;
        }
    }

    public static void at(String id) {
        CURRENT.set(id);
    }

    public static void put(String id, BufferedImage img) {
        READY.put(id, img);
        pixels += (long) img.getWidth() * img.getHeight();
    }

    public static void clearCurrent() {
        CURRENT.remove();
    }

    public static void end() {
        CURRENT.remove();
        maybeSave();
    }

    public static BufferedImage take() {
        String id = CURRENT.get();
        if (id == null) {
            return null;
        }
        BufferedImage img = READY.remove(id);
        if (img != null) {
            pixels -= (long) img.getWidth() * img.getHeight();
        }
        return img;
    }

    public static BufferedImage decode(InputStream in) throws IOException {
        byte[] data = readAll(in);
        final BufferedImage img = FastPng.decode(data);
        if (img != null) {
            return img;
        }
        return ImageIO.read(new ByteArrayInputStream(data));
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, in.available()));
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    public static void restart(TextureManager manager, ResourceManager resources) {
        final int gen = ++generation;
        READY.clear();
        pixels = 0;
        Thread t = new Thread(() -> run(manager, resources, gen), "Apex-Predecode");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 2);
        t.start();
    }

    private static void run(TextureManager manager, ResourceManager resources, int gen) {
        try {
            List<String> ids = new ArrayList<>();
            synchronized (TexturePredecode.class) {
                if (!loadedList) {
                    loadedList = true;
                    if (LIST.isFile()) {
                        try (BufferedReader r =
                                new BufferedReader(
                                        new InputStreamReader(
                                                new FileInputStream(LIST),
                                                StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = r.readLine()) != null) {
                                line = line.trim();
                                if (!line.isEmpty()) {
                                    SEEN.add(line);
                                }
                            }
                        }
                    }
                }
            }
            ids.addAll(SEEN);
            Collections.sort(ids);
            int done = 0;
            for (String id : ids) {
                if (gen != generation) {
                    return;
                }
                if (pixels > MAX_PIXELS) {
                    break;
                }
                Identifier ident;
                try {
                    ident = new Identifier(id);
                } catch (Throwable e) {
                    continue;
                }
                if (manager.get(ident) != null || READY.containsKey(id)) {
                    continue;
                }
                try (InputStream in = resources.getResource(ident).asStream()) {
                    BufferedImage img = decode(in);
                    if (img == null || (long) img.getWidth() * img.getHeight() > (4L << 20)) {
                        continue;
                    }
                    if (gen != generation) {
                        return;
                    }
                    READY.put(id, img);
                    pixels += (long) img.getWidth() * img.getHeight();
                    done++;
                } catch (Throwable e) {
                }
                if ((done & 7) == 7) {
                    Thread.sleep(1);
                }
            }
        } catch (Throwable t) {
        }
    }

    private static void maybeSave() {
        if (!dirty) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSave < 20_000) {
            return;
        }
        lastSave = now;
        dirty = false;
        final List<String> copy = new ArrayList<>(SEEN);
        Thread t =
                new Thread(
                        () -> {
                            try {
                                Collections.sort(copy);
                                LIST.getParentFile().mkdirs();
                                try (Writer w =
                                        new OutputStreamWriter(
                                                new FileOutputStream(LIST),
                                                StandardCharsets.UTF_8)) {
                                    for (String s : copy) {
                                        w.write(s);
                                        w.write('\n');
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                        },
                        "Apex-TexList");
        t.setDaemon(true);
        t.start();
    }
}
