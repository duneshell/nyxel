package dev.apex.misc;

import dev.apex.Apex;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL45C;

public final class BeamGame {
    private BeamGame() {}

    static volatile boolean drewThisFrame;
    private static long nextRealAt;
    private static boolean broken, linked;
    private static int prog, vao;
    private static int uIvp, uVp, uCam, uSize, uMode, uFogC, uFogP, uTint, uMaxT, uPix, uAo;
    private static final int[] VIEWPORT = new int[4];
    private static final SiteMemo MEMO = new SiteMemo("beam terrain pass", 11);

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    private static void link() throws Exception {
        final Class<?> V = void.class,
                I = int.class,
                Z = boolean.class,
                F = float.class,
                J = long.class;
        h("GL32C", "glWaitSync", V, J, I, J);
    }

    private static int shader(int type, String src) throws Throwable {
        final int sh = (int) GL20C.glCreateShader(type);
        GL20C.glShaderSource(sh, (CharSequence) src);
        GL20C.glCompileShader(sh);
        if ((int) GL20C.glGetShaderi(sh, 35713) == 0) {
            throw new IllegalStateException(
                    "beam shader: " + (String) GL20C.glGetShaderInfoLog(sh));
        }
        return sh;
    }

    private static void build() throws Throwable {
        link();
        prog = (int) GL20C.glCreateProgram();
        GL20C.glAttachShader(prog, shader(0x8B31, Hitchless.beamVs()));
        GL20C.glAttachShader(prog, shader(0x8B30, Hitchless.beamFs()));
        GL20C.glLinkProgram(prog);
        if ((int) GL20C.glGetProgrami(prog, 35714) == 0) {
            throw new IllegalStateException(
                    "beam program: " + (String) GL20C.glGetProgramInfoLog(prog));
        }
        GL20C.glUseProgram(prog);
        final String[] samplers = {"ind", "bricks", "mats", "atlas", "lmap", "tG", "tF", "tW"};
        for (int i = 0; i < samplers.length; i++) {
            GL20C.glUniform1i(loc(samplers[i]), 8 + i);
        }
        uIvp = loc("IVP");
        uVp = loc("VP");
        uCam = loc("camW");
        uSize = loc("size");
        uMode = loc("mode");
        uFogC = loc("fogC");
        uFogP = loc("fogP");
        uTint = loc("tintOff");
        uMaxT = loc("maxT");
        uPix = loc("pixA");
        uAo = loc("aoOn");
        GL20C.glUseProgram(0);
        vao = HitchVao.create();
        linked = true;
    }

    private static int loc(String n) throws Throwable {
        return (int) GL20C.glGetUniformLocation(prog, (CharSequence) n);
    }

    public static boolean layer(
            net.minecraft.client.render.block.BlockLayer layer, double cx, double cy, double cz) {
        if (layer == net.minecraft.client.render.block.BlockLayer.TRANSLUCENT) {
            timeEnd();
            return false;
        }
        if (layer != net.minecraft.client.render.block.BlockLayer.SOLID) {
            return drewThisFrame;
        }
        drewThisFrame = false;
        final long now = System.nanoTime();
        if (!broken) {
            try {
                sync(now);
            } catch (Throwable t) {
                broken = true;
                Apex.LOG.warn(
                        "Beam in the game's frames: its voxel copy failed (the meshes draw the terrain as before)",
                        t);
            }
        }
        timeBegin();
        if (broken || gIdx == null || !Hitchless.beamGameUsable()) {
            return false;
        }
        if (now >= nextRealAt) {
            nextRealAt = now + 1_000_000_000L;
            return false;
        }
        if (!beamCheaper(cx, cy, cz, now)) {
            return false;
        }
        try {
            drewThisFrame = draw(cx, cy, cz);
        } catch (Throwable t) {
            broken = true;
            drewThisFrame = false;
            Apex.LOG.warn(
                    "Beam in the game's frames: off after an error (the meshes draw the terrain as before)",
                    t);
        }
        return drewThisFrame;
    }

    private static boolean draw(double cx, double cy, double cz) throws Throwable {
        final float[] pj = FrameHold.projection(), mv = FrameHold.modelView();
        if (pj == null || mv == null) {
            return false;
        }
        if (!linked) {
            build();
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final net.minecraft.client.render.texture.Texture atlas =
                mc.getTextureManager()
                        .get(net.minecraft.client.render.texture.TextureAtlas.BLOCKS_LOCATION);
        final net.minecraft.client.render.texture.DynamicTexture light =
                ((dev.apex.mixin.LightmapAccessor) mc.gameRenderer).nyxel$lightmap();
        if (atlas == null || light == null) {
            return false;
        }
        final double[] vp = Hitchless.mul4(Hitchless.toDp(pj), Hitchless.toDp(mv));
        final double[] ivp = Hitchless.inv4(vp);
        if (ivp == null) {
            return false;
        }
        if (MEMO.ask()) {
            GL11C.glGetIntegerv(0x0BA2, VIEWPORT);
            final int[] tmp = new int[1];
            GL11C.glGetIntegerv(0x8B8D, tmp);
            final int p0 = tmp[0];
            GL11C.glGetIntegerv(0x85B5, tmp);
            final int v0 = tmp[0];
            GL11C.glGetIntegerv(0x0B74, tmp);
            final int f0 = tmp[0];
            final boolean m0 = (boolean) GL11C.glGetBoolean(0x0B72);
            final boolean d0 = (boolean) GL11C.glIsEnabled(0x0B71);
            final boolean b0 = (boolean) GL11C.glIsEnabled(0x0BE2);
            final boolean c0 = (boolean) GL11C.glIsEnabled(0x0B44);
            for (int i = 0; i < 4; i++) {
                MEMO.put(i, VIEWPORT[i]);
            }
            MEMO.put(4, p0);
            MEMO.put(5, v0);
            MEMO.put(6, f0);
            MEMO.put(7, m0);
            MEMO.put(8, d0);
            MEMO.put(9, b0);
            MEMO.put(10, c0);
            MEMO.done();
        }
        for (int i = 0; i < 4; i++) {
            VIEWPORT[i] = MEMO.getInt(i);
        }
        final int oldProg = MEMO.getInt(4);
        final int oldVao = MEMO.getInt(5);
        final int oldFunc = MEMO.getInt(6);
        final boolean oldMask = MEMO.getBool(7);
        final boolean oldDepth = MEMO.getBool(8);
        final boolean oldBlend = MEMO.getBool(9);
        final boolean oldCull = MEMO.getBool(10);
        final int w = VIEWPORT[2], h = VIEWPORT[3];
        if (w <= 0 || h <= 0) {
            return false;
        }
        try {
            final int ox = VoxelWorld.originX(gIdx), oz = VoxelWorld.originZ(gIdx);
            final net.minecraft.client.options.GameOptions o = mc.options;
            GL20C.glUseProgram(prog);
            GL20C.glUniformMatrix4fv(uIvp, false, Hitchless.toFp(ivp));
            GL20C.glUniformMatrix4fv(uVp, false, Hitchless.toFp(vp));
            GL20C.glUniform3f(uCam, (float) (cx - ox), (float) cy, (float) (cz - oz));
            GL20C.glUniform2f(uSize, (float) w, (float) h);
            GL20C.glUniform1i(uMode, 0);
            boolean fogOn = false;
            float fs = 0.0F, fe = 1.0F, fr = 0.0F, fg = 0.0F, fb = 0.0F;
            try {
                fogOn = dev.apex.terrain.Fog.fogEnabled() && dev.apex.terrain.Fog.fogMode() == 9729;
                fs = dev.apex.terrain.Fog.fogStart();
                fe = dev.apex.terrain.Fog.fogEnd();
                final dev.apex.mixin.GameRendererLightInvoker gr =
                        (dev.apex.mixin.GameRendererLightInvoker) mc.gameRenderer;
                fr = gr.nyxel$fogRed();
                fg = gr.nyxel$fogGreen();
                fb = gr.nyxel$fogBlue();
            } catch (Throwable ignored) {
                fogOn = false;
            }
            GL20C.glUniform4f(uFogC, fr, fg, fb, 1.0F);
            GL20C.glUniform3f(uFogP, fogOn ? 1.0F : 0.0F, fs, fe);
            GL20C.glUniform2f(
                    uTint,
                    (float) Math.floorMod(ox, VoxelWorld.WB),
                    (float) Math.floorMod(oz, VoxelWorld.WB));
            GL20C.glUniform1f(uMaxT, (float) (Math.max(2, o.viewDistance) * 16 + 8));
            GL20C.glUniform1f(uPix, (float) (2.0 / (Math.abs(pj[5]) * h)));
            GL20C.glUniform1i(uAo, o.ambientOcclusion > 0 ? 1 : 0);
            final int[] tex = {
                gInd, gBricks, gMats, atlas.getGlId(), light.getGlId(), gTG, gTF, gTW
            };
            for (int i = 0; i < tex.length; i++) {
                GL45C.glBindTextureUnit(8 + i, tex[i]);
            }
            GL30C.glBindVertexArray(vao);
            GL11C.glEnable(0x0B71);
            GL11C.glDepthFunc(0x0203);
            GL11C.glDepthMask(true);
            GL11C.glDisable(0x0BE2);
            GL11C.glDisable(0x0B44);
            GL11C.glDrawArrays(4, 0, 3);
        } finally {
            for (int i = 0; i < 8; i++) {
                GL45C.glBindTextureUnit(8 + i, 0);
            }
            GL30C.glBindVertexArray(oldVao);
            GL20C.glUseProgram(oldProg);
            GL11C.glDepthFunc(oldFunc);
            GL11C.glDepthMask(oldMask);
            if (oldDepth) {
                GL11C.glEnable(0x0B71);
            } else {
                GL11C.glDisable(0x0B71);
            }
            if (oldBlend) {
                GL11C.glEnable(0x0BE2);
            }
            if (oldCull) {
                GL11C.glEnable(0x0B44);
            }
        }
        return true;
    }

    private static final int TS = 64;
    private static boolean tInit, tBroken, tOpen;
    private static int[] tq;
    private static int tbuf, tSlot;
    private static java.nio.ByteBuffer tmap;
    private static final boolean[] tBeam = new boolean[TS], tLive = new boolean[TS];
    private static int tFrame;
    private static double beamGpuMs = -1.0, meshGpuMs = -1.0;
    private static boolean useBeam = true;
    private static long beamBadAt;
    private static double badX, badY, badZ, badFx, badFy, badFz;

    private static boolean timeInit() {
        if (tInit) {
            return !tBroken;
        }
        tInit = true;
        try {
            final Class<?> V = void.class, I = int.class, J = long.class;
            if (createBuffer == null) {
                createBuffer = h("GL45C", "glCreateBuffers", I);
                bufferStorage = h("GL45C", "glNamedBufferStorage", V, I, J, I);
                mapRange =
                        h("GL45C", "glMapNamedBufferRange", java.nio.ByteBuffer.class, I, J, J, I);
            }
            tq = new int[TS * 2];
            GL15C.glGenQueries(tq);
            tbuf = (int) createBuffer.invoke();
            final int flags = 0x1 | 0x40 | 0x80;
            bufferStorage.invoke(tbuf, (long) TS * 16L, flags);
            final java.nio.ByteBuffer m =
                    (java.nio.ByteBuffer) mapRange.invoke(tbuf, 0L, (long) TS * 16L, flags);
            if (m == null) {
                tBroken = true;
                return false;
            }
            tmap = m.order(java.nio.ByteOrder.nativeOrder());
            for (int i = 0; i < TS * 2; i++) {
                tmap.putLong(i * 8, 0L);
            }
            return true;
        } catch (Throwable t) {
            tBroken = true;
            return false;
        }
    }

    private static void stamp(int q) throws Throwable {
        GL33C.glQueryCounter(tq[q], 0x8E28);
    }

    private static void timeBegin() {
        tOpen = false;
        if (!timeInit()) {
            return;
        }
        harvest();
        try {
            final int s = tFrame & (TS - 1);
            tmap.putLong(s * 16, 0L);
            tmap.putLong(s * 16 + 8, 0L);
            stamp(s * 2);
            tSlot = s;
            tOpen = true;
        } catch (Throwable t) {
            tBroken = true;
        }
    }

    private static void timeEnd() {
        if (!tOpen) {
            return;
        }
        tOpen = false;
        try {
            stamp(tSlot * 2 + 1);
            tBeam[tSlot] = drewThisFrame;
            tLive[tSlot] = true;
            tFrame++;
        } catch (Throwable t) {
            tBroken = true;
        }
    }

    private static void harvest() {
        for (int back = 2; back <= 5; back++) {
            final int s = (tFrame - back) & (TS - 1);
            if (!tLive[s]) {
                continue;
            }
            final long a = tmap.getLong(s * 16), b = tmap.getLong(s * 16 + 8);
            if (a == 0L || b == 0L) {
                if (back == 5) {
                    tLive[s] = false;
                    continue;
                }
                try {
                    GL45C.glGetQueryBufferObjecti64v(tq[s * 2], tbuf, 0x9194, (long) s * 16L);
                    GL45C.glGetQueryBufferObjecti64v(
                            tq[s * 2 + 1], tbuf, 0x9194, (long) s * 16L + 8L);
                } catch (Throwable t) {
                    tBroken = true;
                    return;
                }
                continue;
            }
            tLive[s] = false;
            final double ms = (b - a) / 1.0e6;
            if (ms < 0.0 || ms > 1000.0) {
                continue;
            }
            if (tBeam[s]) {
                beamGpuMs = beamGpuMs < 0.0 ? ms : beamGpuMs + (ms - beamGpuMs) * 0.2;
                if (useBeam && meshGpuMs >= 0.0 && ms > Math.max(4.0, meshGpuMs * 4.0)) {
                    beamBad();
                }
            } else {
                meshGpuMs = meshGpuMs < 0.0 ? ms : meshGpuMs + (ms - meshGpuMs) * 0.2;
            }
        }
    }

    private static double lastCx, lastCy, lastCz;

    private static void beamBad() {
        useBeam = false;
        beamBadAt = System.nanoTime();
        badX = lastCx;
        badY = lastCy;
        badZ = lastCz;
        final float[] mv = FrameHold.modelView();
        if (mv != null) {
            badFx = mv[2];
            badFy = mv[6];
            badFz = mv[10];
        }
    }

    private static boolean beamCheaper(double cx, double cy, double cz, long now) {
        lastCx = cx;
        lastCy = cy;
        lastCz = cz;
        if (tBroken || !tInit) {
            return true;
        }
        if (useBeam) {
            if (beamGpuMs >= 0.0 && meshGpuMs >= 0.0 && beamGpuMs > meshGpuMs * 1.15 + 0.05) {
                beamBad();
                return false;
            }
            return true;
        }
        if (now - beamBadAt < 2_000_000_000L) {
            return false;
        }
        final double dx = cx - badX, dy = cy - badY, dz = cz - badZ;
        boolean changed = dx * dx + dy * dy + dz * dz > 64.0;
        final float[] mv = FrameHold.modelView();
        if (!changed && mv != null) {
            final double dot = mv[2] * badFx + mv[6] * badFy + mv[10] * badFz;
            changed = dot < 0.707;
        }
        if (!changed) {
            return false;
        }
        useBeam = true;
        beamGpuMs = -1.0;
        return true;
    }

    private static final int RING = 16 << 20,
            QUARTER = RING / 4,
            FRAME_BUDGET = 3 << 20,
            UNPACK = 0x88EC;
    private static boolean gInit;
    private static int gInd,
            gBricks,
            gMats,
            gTG,
            gTF,
            gTW,
            pbo,
            gMatsUp,
            gBrickSeq,
            wantEpoch = -1,
            curQ = -1;
    private static VoxelWorld.Index gIdx;
    private static java.nio.ByteBuffer ring;
    private static long head, lastGameSync;
    private static final long[] qMark = new long[4];
    private static final int[] qFrame = new int[4];
    private static int frameNo;
    private static MethodHandle createBuffer, bufferStorage, mapRange;

    private static void initCopy() throws Throwable {
        final Class<?> V = void.class, I = int.class, J = long.class;
        createBuffer = h("GL45C", "glCreateBuffers", I);
        bufferStorage = h("GL45C", "glNamedBufferStorage", V, I, J, I);
        mapRange = h("GL45C", "glMapNamedBufferRange", java.nio.ByteBuffer.class, I, J, J, I);
        final int W = VoxelWorld.W, H = VoxelWorld.H;
        gInd = tex3D(0x8236, W, H, W);
        gBricks = tex3D(0x8236, VoxelWorld.BX * 16, VoxelWorld.BY * 16, VoxelWorld.BZ * 16);
        gMats = tex2D(0x8814, VoxelWorld.MAT_TEXELS, VoxelWorld.MAT_MAX);
        gTG = tex2D(0x8058, VoxelWorld.WB, VoxelWorld.WB);
        gTF = tex2D(0x8058, VoxelWorld.WB, VoxelWorld.WB);
        gTW = tex2D(0x8058, VoxelWorld.WB, VoxelWorld.WB);
        pbo = (int) createBuffer.invoke();
        final int flags = 0x2 | 0x40 | 0x80;
        bufferStorage.invoke(pbo, (long) RING, flags);
        final java.nio.ByteBuffer m =
                (java.nio.ByteBuffer) mapRange.invoke(pbo, 0L, (long) RING, flags);
        if (m == null) {
            throw new IllegalStateException("upload buffer could not be mapped");
        }
        ring = m.order(java.nio.ByteOrder.nativeOrder());
        java.util.Arrays.fill(qMark, Long.MIN_VALUE);
        gInit = true;
    }

    private static int tex3D(int fmt, int w, int h, int d) throws Throwable {
        final int t = (int) GL45C.glCreateTextures(0x806F);
        GL45C.glTextureStorage3D(t, 1, fmt, w, h, d);
        GL45C.glTextureParameteri(t, 0x2801, 0x2600);
        GL45C.glTextureParameteri(t, 0x2800, 0x2600);
        return t;
    }

    private static int tex2D(int fmt, int w, int h) throws Throwable {
        final int t = (int) GL45C.glCreateTextures(0x0DE1);
        GL45C.glTextureStorage2D(t, 1, fmt, w, h);
        GL45C.glTextureParameteri(t, 0x2801, 0x2600);
        GL45C.glTextureParameteri(t, 0x2800, 0x2600);
        return t;
    }

    private static boolean quarterFree(int q) {
        if (qMark[q] == Long.MIN_VALUE) {
            return true;
        }
        if (dev.apex.gl.FrameFence.on()) {
            return dev.apex.gl.FrameFence.passed(qMark[q]);
        }
        return frameNo - qFrame[q] >= 8;
    }

    private static long reserve(int bytes, int[] budget) {
        if (bytes > budget[0]) {
            return -1L;
        }
        long at = head;
        if (at + bytes > RING) {
            at = 0L;
        }
        final int q0 = (int) (at / QUARTER), q1 = (int) ((at + bytes - 1) / QUARTER);
        for (int q = q0; q <= q1; q++) {
            if (q != curQ && !quarterFree(q)) {
                return -1L;
            }
        }
        for (int q = q0; q <= q1; q++) {
            qMark[q] = Long.MAX_VALUE;
            curQ = q;
        }
        head = at + bytes;
        budget[0] -= bytes;
        return at;
    }

    private static void sync(long now) throws Throwable {
        final long ls = VoxelWorld.lastSync;
        if (ls == 0L || now - ls > 3_000_000_000L) {
            return;
        }
        if (!gInit) {
            initCopy();
        }
        frameNo++;
        if (lastGameSync == 0L || now - lastGameSync > 500_000_000L) {
            VoxelWorld.gameSync = now;
            wantEpoch = VoxelWorld.epoch;
            VoxelWorld.requestReset = true;
            gIdx = null;
            gMatsUp = 0;
        }
        lastGameSync = now;
        VoxelWorld.gameSync = now;
        if (gIdx != null && VoxelWorld.epoch != epochOf) {
            gIdx = null;
        }
        final int[] budget = {FRAME_BUDGET};
        boolean bound = false;
        try {
            for (int n = 0; n < 64; n++) {
                final VoxelWorld.Brick b = VoxelWorld.GAME_BRICKS.peek();
                if (b == null) {
                    break;
                }
                final long at = reserve(4096 * 4, budget);
                if (at < 0L) {
                    break;
                }
                VoxelWorld.GAME_BRICKS.poll();
                if (!bound) {
                    bound = bindUnpack();
                }
                ringAt(at).asIntBuffer().put(b.cells);
                final int bx = b.slot % VoxelWorld.BX,
                        by = b.slot / VoxelWorld.BX % VoxelWorld.BY,
                        bz = b.slot / (VoxelWorld.BX * VoxelWorld.BY);
                GL45C.glTextureSubImage3D(
                        gBricks, 0, bx * 16, by * 16, bz * 16, 16, 16, 16, 0x8D94, 0x1405, at);
                gBrickSeq = b.seq;
            }
            for (int n = 0; n < 64; n++) {
                final VoxelWorld.Tint t = VoxelWorld.GAME_TINTS.peek();
                if (t == null) {
                    break;
                }
                final long at = reserve(3 * 256 * 4, budget);
                if (at < 0L) {
                    break;
                }
                VoxelWorld.GAME_TINTS.poll();
                if (!bound) {
                    bound = bindUnpack();
                }
                final int xo = Math.floorMod(t.x0, VoxelWorld.WB),
                        zo = Math.floorMod(t.z0, VoxelWorld.WB);
                final int[][] all = {t.grass, t.foliage, t.water};
                final int[] dst = {gTG, gTF, gTW};
                for (int k = 0; k < 3; k++) {
                    final long o = at + k * 1024L;
                    ringAt(o).asIntBuffer().put(all[k]);
                    GL45C.glTextureSubImage2D(dst[k], 0, xo, zo, 16, 16, 0x1908, 0x1401, o);
                }
            }
            final int mc = VoxelWorld.matCount;
            if (mc != gMatsUp) {
                final int bytes = mc * VoxelWorld.MAT_TEXELS * 16;
                final long at = reserve(bytes, budget);
                if (at >= 0L) {
                    if (!bound) {
                        bound = bindUnpack();
                    }
                    ringAt(at)
                            .asFloatBuffer()
                            .put(VoxelWorld.mats, 0, mc * VoxelWorld.MAT_TEXELS * 4);
                    GL45C.glTextureSubImage2D(
                            gMats, 0, 0, 0, VoxelWorld.MAT_TEXELS, mc, 0x1908, 0x1406, at);
                    gMatsUp = mc;
                }
            }
            final VoxelWorld.Index idx = VoxelWorld.index;
            if (idx != null
                    && idx != gIdx
                    && idx.seq <= gBrickSeq
                    && (wantEpoch < 0 || VoxelWorld.epoch != wantEpoch)) {
                final int bytes = idx.ind.length * 4;
                final long at = reserve(bytes, budget);
                if (at >= 0L) {
                    if (!bound) {
                        bound = bindUnpack();
                    }
                    ringAt(at).asIntBuffer().put(idx.ind);
                    GL45C.glTextureSubImage3D(
                            gInd,
                            0,
                            0,
                            0,
                            0,
                            VoxelWorld.W,
                            VoxelWorld.H,
                            VoxelWorld.W,
                            0x8D94,
                            0x1405,
                            at);
                    gIdx = idx;
                    epochOf = VoxelWorld.epoch;
                    wantEpoch = -1;
                    VoxelWorld.gameIndexVersion = idx.version;
                }
            }
        } finally {
            if (bound) {
                GL15C.glBindBuffer(UNPACK, 0);
            }
            final long mk = dev.apex.gl.FrameFence.mark();
            for (int q = 0; q < 4; q++) {
                if (qMark[q] == Long.MAX_VALUE) {
                    qMark[q] = mk;
                    qFrame[q] = frameNo;
                }
            }
        }
    }

    private static int epochOf = -1;

    private static java.nio.ByteBuffer ringAt(long at) {
        return ring.duplicate()
                .order(java.nio.ByteOrder.nativeOrder())
                .position((int) at)
                .slice()
                .order(java.nio.ByteOrder.nativeOrder());
    }

    private static boolean bindUnpack() throws Throwable {
        GL15C.glBindBuffer(UNPACK, pbo);
        GL11C.glPixelStorei(0x0CF2, 0);
        GL11C.glPixelStorei(0x806E, 0);
        GL11C.glPixelStorei(0x0CF4, 0);
        GL11C.glPixelStorei(0x0CF3, 0);
        GL11C.glPixelStorei(0x806D, 0);
        GL11C.glPixelStorei(0x0CF5, 4);
        return true;
    }
}
