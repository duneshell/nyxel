package dev.apex.misc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;

public final class HudHold {
    private HudHold() {}

    public static boolean inside;

    private static RenderTarget fb;
    private static final HoldGate GATE = new HoldGate();
    private static boolean valid, failed;
    private static long lastCapture, lastCall;
    private static double frameNanos = 1.0e7;
    private static int slotWas = -1, stateWas = -1;

    private static int state(Minecraft mc) {
        return (mc.screen != null ? 1 : 0)
                | (mc.options.debugEnabled ? 2 : 0)
                | (mc.options.hideGui ? 4 : 0)
                | (mc.options.perspective << 3);
    }

    public static boolean usable() {
        final long now = System.nanoTime();
        final long dt = now - lastCall;
        lastCall = now;
        if (dt > 0L && dt < 250_000_000L) {
            frameNanos += (dt - frameNanos) * 0.05;
        }
        if (failed || !GLX.useFbo()) {
            return false;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.world == null) {
            return false;
        }
        final double interval = 1.0e9 / Math.max(10, ApexConfig.hudHoldFps);
        if (frameNanos > interval * 0.625 || !GATE.frame(true)) {
            valid = false;
            return false;
        }
        return true;
    }

    public static boolean due() {
        final Minecraft mc = Minecraft.getInstance();
        final long now = System.nanoTime();
        final int slot = mc.player.inventory.selectedSlot;
        final int st = state(mc);
        final boolean size = fb == null || fb.width != mc.width || fb.height != mc.height;
        if (!valid
                || size
                || slot != slotWas
                || st != stateWas
                || now - lastCapture >= 1_000_000_000L / Math.max(10, ApexConfig.hudHoldFps)) {
            slotWas = slot;
            stateWas = st;
            lastCapture = now;
            return true;
        }
        return false;
    }

    public static void beginCapture() {
        final Minecraft mc = Minecraft.getInstance();
        try {
            if (fb == null) {
                fb = new RenderTarget(mc.width, mc.height, true);
                fb.setFilterMode(9728);
            } else if (fb.width != mc.width || fb.height != mc.height) {
                fb.resize(mc.width, mc.height);
                fb.setFilterMode(9728);
            }
            fb.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            fb.clear();
            fb.bindWrite(true);
            inside = true;
        } catch (Throwable t) {
            failed = true;
            inside = false;
            mc.getRenderTarget().bindWrite(true);
            Apex.LOG.warn("HUD hold switched off, the HUD is drawn every frame", t);
        }
    }

    public static void endCapture() {
        inside = false;
        valid = !failed;
        Minecraft.getInstance().getRenderTarget().bindWrite(true);
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    }

    public static void paste(int w, int h) {
        if (!valid || fb == null) {
            return;
        }
        GlStateManager.disableDepthTest();
        GlStateManager.depthMask(false);
        GlStateManager.disableAlphaTest();
        GlStateManager.disableLighting();
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(1, 771, 1, 771);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        fb.bindRead();
        final float u = (float) fb.viewWidth / fb.width;
        final float v = (float) fb.viewHeight / fb.height;
        final Tessellator t = Tessellator.getInstance();
        final BufferBuilder b = t.getBuilder();
        b.begin(7, DefaultVertexFormat.POSITION_TEX);
        b.vertex(0.0, h, 0.0).texture(0.0, 0.0).nextVertex();
        b.vertex(w, h, 0.0).texture(u, 0.0).nextVertex();
        b.vertex(w, 0.0, 0.0).texture(u, v).nextVertex();
        b.vertex(0.0, 0.0, 0.0).texture(0.0, v).nextVertex();
        t.end();
        fb.unbindRead();
        GlStateManager.depthMask(true);
        GlStateManager.enableDepthTest();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableLighting();
        GlStateManager.enableAlphaTest();
    }

    public static int pictureTexture() {
        return valid && fb != null && !failed ? fb.colorTextureId : 0;
    }

    public static boolean picture() {
        return valid && !failed;
    }
}
