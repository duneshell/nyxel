package dev.apex.misc;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class SkinFast {
    private SkinFast() {}

    private static final byte[] SIG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static ImageReader reader;

    public static synchronized BufferedImage read(File file) throws IOException {
        byte[] data = readAll(file);
        if (data != null && isPng(data)) {
            try {
                if (reader == null) {
                    reader = newPngReader();
                }
                if (reader != null) {
                    try (ImageInputStream in =
                            new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
                        reader.setInput(in, true, true);
                        return reader.read(0);
                    } finally {
                        reader.reset();
                    }
                }
            } catch (Throwable t) {
                reader = null;
            }
        }
        return ImageIO.read(file);
    }

    private static byte[] readAll(File f) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = r.length();
            if (len < 8 || len > (8 << 20)) {
                return null;
            }
            byte[] b = new byte[(int) len];
            r.readFully(b);
            return b;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean isPng(byte[] d) {
        for (int i = 0; i < 8; i++) {
            if (d[i] != SIG[i]) {
                return false;
            }
        }
        return true;
    }

    private static ImageReader newPngReader() {
        Iterator<ImageReader> it = ImageIO.getImageReadersByFormatName("png");
        return it.hasNext() ? it.next() : null;
    }

    public static void warmUp() {
        Thread t =
                new Thread(
                        () -> {
                            try {
                                BufferedImage img =
                                        new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                                for (int y = 0; y < 64; y++) {
                                    for (int x = 0; x < 64; x++) {
                                        img.setRGB(
                                                x,
                                                y,
                                                0xFF000000
                                                        | (x * 4) << 16
                                                        | (y * 4) << 8
                                                        | (x ^ y));
                                    }
                                }
                                ByteArrayOutputStream out = new ByteArrayOutputStream();
                                ImageIO.write(img, "png", out);
                                byte[] png = out.toByteArray();
                                ImageReader r = newPngReader();
                                for (int i = 0; i < 60 && r != null; i++) {
                                    try (ImageInputStream in =
                                            new MemoryCacheImageInputStream(
                                                    new ByteArrayInputStream(png))) {
                                        r.setInput(in, true, true);
                                        r.read(0);
                                    } finally {
                                        r.reset();
                                    }
                                }
                                if (r != null) {
                                    r.dispose();
                                }
                                ImageIO.read(new ByteArrayInputStream(png));
                            } catch (Throwable ignored) {
                            }
                        },
                        "Apex-Warmup");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
