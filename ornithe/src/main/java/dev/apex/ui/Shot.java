package dev.apex.ui;

import dev.apex.Apex;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EnderCrystalEntity;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

/**
 * {@code /nyxelshot}: holds the camera still and saves one picture to {@code config/nyxel-shots}.
 * Also the capture primitive of {@link Diff}. The read-back is a {@code glReadPixels} that waits
 * for the GPU: used for one frame per picture, nothing runs while idle.
 */
final class Shot {
    private Shot() {}

    static final int SETTLE = 12;
    static int w, h;
    private static Entity camera, previous;
    private static boolean single;
    private static int wait;

    /** Holds the view of the player with a stand-in camera; false when there is no world. */
    static boolean hold() {
        final Minecraft mc = Minecraft.getInstance();
        if (camera != null || mc.world == null || mc.player == null) {
            return false;
        }
        final Entity p = mc.player;
        camera = new EnderCrystalEntity(mc.world);
        camera.x = camera.prevX = camera.prevTickX = p.x;
        camera.y = camera.prevY = camera.prevTickY = p.y + p.getEyeHeight() - camera.getEyeHeight();
        camera.z = camera.prevZ = camera.prevTickZ = p.z;
        camera.yaw = camera.prevYaw = p.yaw;
        camera.pitch = camera.prevPitch = p.pitch;
        previous = mc.getCamera();
        mc.setCamera(camera);
        return true;
    }

    static void release() {
        final Minecraft mc = Minecraft.getInstance();
        if (camera != null && mc.player != null) {
            mc.setCamera(previous != null ? previous : mc.player);
        }
        camera = null;
    }

    static boolean busy() {
        return camera != null;
    }

    /** RGBA of the frame buffer, rows bottom to top. */
    static byte[] grab() {
        final Minecraft mc = Minecraft.getInstance();
        w = mc.width;
        h = mc.height;
        final ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        final byte[] a = new byte[w * h * 4];
        b.get(a);
        return a;
    }

    /** With {@code mark}, differing pixels are painted red over a dimmed picture. */
    static void save(byte[] rgba, byte[] mark, String name) {
        final BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int i = (h - 1 - y) * w + x, o = i * 4;
                int r = rgba[o] & 255, g = rgba[o + 1] & 255, bl = rgba[o + 2] & 255;
                if (mark != null) {
                    if (mark[i] != 0) {
                        r = 255;
                        g = bl = 0;
                    } else {
                        r >>= 2;
                        g >>= 2;
                        bl >>= 2;
                    }
                }
                img.setRGB(x, y, r << 16 | g << 8 | bl);
            }
        }
        final File dir = new File("config/nyxel-shots");
        try {
            dir.mkdirs();
            javax.imageio.ImageIO.write(img, "png", new File(dir, name + ".png"));
        } catch (IOException e) {
            Apex.LOG.info("shot: could not save {} ({})", name, e.toString());
        }
    }

    static boolean command(String s) {
        if (!s.equalsIgnoreCase("/nyxelshot")) {
            return false;
        }
        if (!busy() && hold()) {
            single = true;
            wait = SETTLE;
        } else {
            Apex.LOG.info("shot: needs a loaded world and no other run");
        }
        return true;
    }

    static void frame() {
        if (single && --wait <= 0) {
            single = false;
            final String name = String.valueOf(System.currentTimeMillis());
            save(grab(), null, name);
            release();
            Apex.LOG.info("shot: saved config/nyxel-shots/{}.png", name);
        }
    }
}
