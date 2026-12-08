package dev.apex.mc;

import dev.apex.misc.HudHold;
import dev.apex.misc.Overscan;
import net.minecraft.client.Minecraft;

public final class FramePasses {
    private FramePasses() {}

    private static boolean pending, pendingViewport;
    private static Thread owner;

    public static boolean worldActive() {
        return Overscan.active();
    }

    public static int worldFbo() {
        return Overscan.fbo();
    }

    public static int worldWidth() {
        return Overscan.width();
    }

    public static int worldHeight() {
        return Overscan.height();
    }

    public static int worldDepthRb() {
        return Overscan.depthRb();
    }

    public static boolean worldDepthIsTexture() {
        return Overscan.depthIsTexture();
    }

    public static int hudTexture() {
        return HudHold.pictureTexture();
    }

    public static boolean hudValid() {
        return HudHold.picture();
    }

    public static boolean deferScreen(boolean setViewport) {
        final Minecraft mc = Minecraft.getInstance();
        if ((mc.world == null)
                || mc.options.debugEnabled
                || !dev.apex.misc.Hitchless.ownsWindow()) {
            return false;
        }
        owner = Thread.currentThread();
        pending = true;
        pendingViewport = setViewport;
        return true;
    }

    public static boolean pending() {
        return pending;
    }

    public static void drawn() {}

    public static void settleScreen() {
        if (!pending || Thread.currentThread() != owner) {
            return;
        }
        pending = false;
        if (Overscan.active()) {
            return;
        }
        Minecraft.getInstance().getRenderTarget().bindWrite(pendingViewport);
    }

    public static void dropScreen() {
        pending = false;
    }
}
