package dev.apex.misc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class FrameHold {
    private FrameHold() {}

    private static final int SIG = 16 + 16 + 3 + 4;

    private static boolean failed;
    private static int checks = 6;

    private static int fbo, colorRb, depthRb, w, h, depthFmtMade;
    private static int tFbo, tW, tH;
    private static boolean valid;
    private static int cTick, cEpoch, cUses;
    private static Object cWorld;
    private static final float[] cSig = new float[SIG];
    private static final double[] cPos = new double[3];

    private static int frameNo, decided = -1, matFrame = -2;
    private static boolean reuse, capture, restored, havePrev;
    private static int prevEpoch;
    private static final float[] proj = new float[16], model = new float[16];
    private static final float[] cur = new float[SIG], prev = new float[SIG];
    private static final double[] curPos = new double[3], prevPos = new double[3];

    private static final HoldGate GATE = new HoldGate();
    private static int wasted, cooldown;

    public static void camera(float[] projection, float[] modelview) {
        if (projection == null
                || modelview == null
                || projection.length < 16
                || modelview.length < 16) {
            return;
        }
        System.arraycopy(projection, 0, proj, 0, 16);
        System.arraycopy(modelview, 0, model, 0, 16);
        matFrame = frameNo;
    }

    static float[] projection() {
        return matFrame == frameNo ? proj : null;
    }

    static float[] modelView() {
        return matFrame == frameNo ? model : null;
    }

    public static void invalidate() {
        valid = false;
        havePrev = false;
    }

    public static void frameEnd() {
        frameNo++;
        if (cooldown > 0) {
            cooldown--;
        }
    }

    private static boolean same(float[] a, float[] b, double[] pa, double[] pb) {
        for (int i = 0; i < SIG; i++) {
            if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) {
                return false;
            }
        }
        return pa[0] == pb[0] && pa[1] == pb[1] && pa[2] == pb[2];
    }

    private static void begin(float tickDelta, int kind) {
        if (decided == frameNo) {
            return;
        }
        decided = frameNo;
        reuse = false;
        capture = false;
        restored = false;
        if (failed) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        final RenderTarget rt = mc.getRenderTarget();
        final Entity cam = mc.getCamera();
        if (matFrame != frameNo
                || rt == null
                || rt.frameBufferId <= 0
                || cam == null
                || mc.world == null
                || !GLX.useFbo()
                || mc.options.anaglyph) {
            invalidate();
            return;
        }
        if (dev.apex.mc.FramePasses.worldActive()) {
            tFbo = dev.apex.mc.FramePasses.worldFbo();
            tW = dev.apex.mc.FramePasses.worldWidth();
            tH = dev.apex.mc.FramePasses.worldHeight();
        } else {
            tFbo = rt.frameBufferId;
            tW = rt.viewWidth;
            tH = rt.viewHeight;
        }
        System.arraycopy(proj, 0, cur, 0, 16);
        System.arraycopy(model, 0, cur, 16, 16);
        cur[32] = dev.apex.terrain.Fog.red;
        cur[33] = dev.apex.terrain.Fog.green;
        cur[34] = dev.apex.terrain.Fog.blue;
        cur[35] = tW;
        cur[36] = tH;
        cur[37] = tFbo;
        cur[38] = kind;
        curPos[0] = cam.prevTickX + (cam.x - cam.prevTickX) * tickDelta;
        curPos[1] = cam.prevTickY + (cam.y - cam.prevTickY) * tickDelta;
        curPos[2] = cam.prevTickZ + (cam.z - cam.prevTickZ) * tickDelta;

        final int epoch = dev.apex.terrain.Terrain.epoch;
        if (valid
                && cTick == Apex.tick
                && cEpoch == epoch
                && cWorld == mc.world
                && same(cur, cSig, curPos, cPos)) {
            reuse = true;
        } else if (havePrev
                && cooldown == 0
                && prevEpoch == epoch
                && same(cur, prev, curPos, prevPos)) {
            capture = true;
        }
        if (!GATE.frame(reuse || capture)) {
            reuse = false;
            capture = false;
        }
        System.arraycopy(cur, 0, prev, 0, SIG);
        prevPos[0] = curPos[0];
        prevPos[1] = curPos[1];
        prevPos[2] = curPos[2];
        prevEpoch = epoch;
        havePrev = true;
    }

    static boolean heldThisFrame() {
        return decided == frameNo && reuse && restored;
    }

    public static boolean skipping(float tickDelta, int kind) {
        begin(tickDelta, kind);
        return reuse && !restored;
    }

    public static boolean layerBegin(BlockLayer layer, float tickDelta) {
        begin(tickDelta, 2);
        if (layer == BlockLayer.TRANSLUCENT) {
            if (reuse && !restored) {
                restore();
            }
            return false;
        }
        return reuse;
    }

    public static void layerEnd(BlockLayer layer) {
        if (layer != BlockLayer.CUTOUT || decided != frameNo) {
            return;
        }
        if (reuse) {
            if (!restored) {
                restore();
            }
        } else if (capture) {
            capture = false;
            snapshot();
        }
    }

    private static void fail(String why) {
        failed = true;
        valid = false;
        destroy();
        Apex.LOG.warn("Frame hold switched off: {}", why);
    }

    private static void destroy() {
        try {
            if (fbo != 0) {
                dev.apex.gl.Del.fbo(fbo);
            }
            if (colorRb != 0) {
                dev.apex.gl.Del.rbo(colorRb);
            }
            if (depthRb != 0) {
                dev.apex.gl.Del.rbo(depthRb);
            }
        } catch (Throwable ignored) {
        }
        fbo = 0;
        colorRb = 0;
        depthRb = 0;
        valid = false;
    }

    private static boolean ensure() {
        final int df = Hitchless.depthFormat() != 0 ? Hitchless.depthFormat() : 33190;
        if (fbo != 0 && w == tW && h == tH && depthFmtMade == df) {
            return true;
        }
        destroy();
        if (tW <= 0 || tH <= 0) {
            return false;
        }
        FrameLean.clearStale();
        w = tW;
        h = tH;
        depthFmtMade = df;
        fbo = GL30.glGenFramebuffers();
        colorRb = GL30.glGenRenderbuffers();
        depthRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(36161, colorRb);
        GL30.glRenderbufferStorage(36161, 32856, w, h);
        GL30.glBindRenderbuffer(36161, depthRb);
        GL30.glRenderbufferStorage(36161, df, w, h);
        GL30.glBindRenderbuffer(36161, 0);
        GL30.glBindFramebuffer(36160, fbo);
        GL30.glFramebufferRenderbuffer(36160, 36064, 36161, colorRb);
        final boolean stencil = df == 0x88F0 || df == 0x8CAD;
        GL30.glFramebufferRenderbuffer(36160, stencil ? 0x821A : 36096, 36161, depthRb);
        final int status = GL30.glCheckFramebufferStatus(36160);
        GL30.glBindFramebuffer(36160, tFbo);
        final int err = GL11.glGetError();
        if (status != 36053 || err != 0) {
            fail("copy framebuffer not usable (status " + status + ", GL error " + err + ")");
            return false;
        }
        checks = Math.max(checks, 3);
        return true;
    }

    private static void blit(int from, int to) {
        GlStateManager.depthMask(true);
        GlStateManager.colorMask(true, true, true, true);
        GL30.glBindFramebuffer(36008, from);
        GL30.glBindFramebuffer(36009, to);
        dev.apex.gl.Brk.blit(0, 0, w, h, 0, 0, w, h, 16384 | 256, 9728);
    }

    private static void snapshot() {
        try {
            final Minecraft mc = Minecraft.getInstance();
            if (!ensure()) {
                return;
            }
            final boolean check = checks > 0;
            if (check) {
                FrameLean.clearStale();
                if (GL11.glGetInteger(36006) != tFbo) {
                    fail(
                            "the world is not drawn into the target it was expected in ("
                                    + tFbo
                                    + ")");
                    return;
                }
            }
            blit(tFbo, fbo);
            GL30.glBindFramebuffer(36160, tFbo);
            if (check) {
                checks--;
                final int err = GL11.glGetError();
                if (err != 0) {
                    fail("copying the frame failed (GL error " + err + ")");
                    return;
                }
            }
            if (valid && cUses == 0) {
                if (++wasted >= 4) {
                    wasted = 0;
                    cooldown = 240;
                }
            } else {
                wasted = 0;
            }
            System.arraycopy(cur, 0, cSig, 0, SIG);
            cPos[0] = curPos[0];
            cPos[1] = curPos[1];
            cPos[2] = curPos[2];
            cTick = Apex.tick;
            cEpoch = dev.apex.terrain.Terrain.epoch;
            cWorld = mc.world;
            cUses = 0;
            valid = true;
        } catch (Throwable t) {
            fail(t.toString());
        }
    }

    private static void restore() {
        restored = true;
        try {
            final boolean check = checks > 0;
            if (check) {
                FrameLean.clearStale();
            }
            blit(fbo, tFbo);
            GL30.glBindFramebuffer(36160, tFbo);
            if (check) {
                checks--;
                final int err = GL11.glGetError();
                if (err != 0) {
                    fail(
                            "putting the copy back failed (GL error "
                                    + err
                                    + "); this one frame has no terrain");
                    return;
                }
            }
            cUses++;
        } catch (Throwable t) {
            fail(t.toString());
        }
    }
}
