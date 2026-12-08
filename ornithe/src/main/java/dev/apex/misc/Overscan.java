package dev.apex.misc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class Overscan {
    private Overscan() {}

    private static volatile boolean active;
    private static boolean broken;
    private static int fbo, color, depth, fw, fh, margin, sw, sh, depthFmtMade;
    private static int matrixMode = 5888;

    public static boolean active() {
        return active;
    }

    private static int target, targetDepth;
    private static boolean targetDepthTex;

    public static int fbo() {
        return target != 0 ? target : fbo;
    }

    public static boolean depthIsTexture() {
        return target != 0 && targetDepthTex;
    }

    public static int depthRb() {
        return target != 0 ? targetDepth : depth;
    }

    public static int width() {
        return fw;
    }

    public static int height() {
        return fh;
    }

    static int margin(int screenHeight) {
        return ApexConfig.hitchless && !broken ? Math.max(8, Math.round(screenHeight * 0.03F)) : 0;
    }

    public static void begin() {
        if ((active || broken || !Hitchless.ownsWindow()) || Hitchless.passThrough()) {
            return;
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.world == null || Hitchless.depthFormat() == 0) {
            return;
        }
        try {
            final RenderTarget rt = mc.getRenderTarget();
            final int m = margin(rt.height);
            if (m == 0) {
                return;
            }
            if (fbo == 0
                    || rt.width != sw
                    || rt.height != sh
                    || m != margin
                    || depthFmtMade != Hitchless.depthFormat()) {
                make(rt.width, rt.height, m);
            }
            target = fbo;
            targetDepth = depth;
            targetDepthTex = false;
            final int direct = Hitchless.directWorld(fw, fh);
            final int dd = direct != 0 ? Hitchless.directDepth() : 0;
            if (direct != 0 && dd != 0) {
                target = direct;
                targetDepth = dd;
                targetDepthTex = true;
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            GL11.glViewport(0, 0, fw, fh);
            active = true;
        } catch (Throwable t) {
            broken = true;
            Apex.LOG.warn("Hitchless overscan: off after an error", t);
        }
    }

    private static void make(int w, int h, int m) {
        if (fbo != 0) {
            dev.apex.gl.Del.fbo(fbo);
            dev.apex.gl.Del.texture(color);
            dev.apex.gl.Del.rbo(depth);
        }
        sw = w;
        sh = h;
        margin = m;
        fw = w + 2 * m;
        fh = h + 2 * m;
        depthFmtMade = Hitchless.depthFormat();
        color = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                32856,
                fw,
                fh,
                0,
                GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE,
                (java.nio.ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        depth = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depth);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, depthFmtMade, fw, fh);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL30.glFramebufferTexture2D(
                GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color, 0);
        final boolean stencil = depthFmtMade == 0x88F0 || depthFmtMade == 0x8CAD;
        GL30.glFramebufferRenderbuffer(
                GL30.GL_FRAMEBUFFER,
                stencil ? 0x821A : GL30.GL_DEPTH_ATTACHMENT,
                GL30.GL_RENDERBUFFER,
                depth);
        final int st = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        if (st != GL30.GL_FRAMEBUFFER_COMPLETE) {
            broken = true;
            Apex.LOG.warn(
                    "Hitchless overscan: the larger target is incomplete (0x{}); off",
                    Integer.toHexString(st));
        }
    }

    public static void end() {
        end(true);
    }

    public static void end(boolean depthToo) {
        if (!active) {
            return;
        }
        active = false;
        final RenderTarget rt = net.minecraft.client.Minecraft.getInstance().getRenderTarget();
        final int src = fbo();
        if (!Hitchless.blitNamed(
                        src,
                        rt.frameBufferId,
                        margin,
                        margin,
                        margin + sw,
                        margin + sh,
                        0,
                        0,
                        sw,
                        sh,
                        GL11.GL_COLOR_BUFFER_BIT)
                || depthToo
                        && !Hitchless.blitNamed(
                                src,
                                rt.frameBufferId,
                                margin,
                                margin,
                                margin + sw,
                                margin + sh,
                                0,
                                0,
                                sw,
                                sh,
                                GL11.GL_DEPTH_BUFFER_BIT)) {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, rt.frameBufferId);
            dev.apex.gl.Brk.blit(
                    margin,
                    margin,
                    margin + sw,
                    margin + sh,
                    0,
                    0,
                    sw,
                    sh,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_NEAREST);
            if (depthToo) {
                dev.apex.gl.Brk.blit(
                        margin,
                        margin,
                        margin + sw,
                        margin + sh,
                        0,
                        0,
                        sw,
                        sh,
                        GL11.GL_DEPTH_BUFFER_BIT,
                        GL11.GL_NEAREST);
            }
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, rt.frameBufferId);
        GL11.glViewport(0, 0, sw, sh);
    }

    public static void matrixMode(int mode) {
        matrixMode = mode;
    }

    public static void identity() {
        if (active && matrixMode == 5889) {
            com.mojang.blaze3d.platform.GlStateManager.scalef(
                    sw / (float) fw, sh / (float) fh, 1.0F);
        }
    }

    public static boolean viewport(int x, int y, int w, int h) {
        if (active && x == 0 && y == 0 && w == sw && h == sh) {
            GL11.glViewport(0, 0, fw, fh);
            return true;
        }
        return false;
    }

    public static boolean bind(RenderTarget target, boolean setViewport) {
        final int ly = Hitchless.layerFbo();
        if (!active || target != net.minecraft.client.Minecraft.getInstance().getRenderTarget()) {
            return false;
        }
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ly != 0 ? ly : fbo());
        if (setViewport) {
            GL11.glViewport(0, 0, fw, fh);
        }
        return true;
    }

    static boolean check(double projAspect, double targetAspect) {
        if (Math.abs(projAspect / targetAspect - 1.0) < 0.01) {
            return true;
        }
        broken = true;
        Apex.LOG.warn(
                "Hitchless overscan: the world's projection was not widened (aspect {} for a {} target); off",
                String.format("%.4f", projAspect),
                String.format("%.4f", targetAspect));
        return false;
    }
}
