package dev.apex.misc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import dev.apex.gl.Surface;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.locks.LockSupport;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.opengl.GL45C;

public final class Hitchless {
    private Hitchless() {}

    public static volatile boolean active;
    private static boolean tried, failed;
    private static int updates;
    private static Surface surface;
    private static volatile Thread presenter;
    private static volatile boolean stop;
    private static volatile int vsyncWanted = -1;

    private static MethodHandle copyImage, texSubImage;
    private static MethodHandle blit, clear, depthMask;

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    private static void bindFb(int target, int fb) {
        dev.apex.gl.LazyState.fbForget();
        GL30C.glBindFramebuffer(target, fb);
    }

    private static void link() throws Exception {
        final Class<?> V = void.class,
                I = int.class,
                J = long.class,
                Z = boolean.class,
                F = float.class,
                S = CharSequence.class;
        h("GL32C", "glWaitSync", V, J, I, J);
        blit = h("GL45C", "glBlitNamedFramebuffer", V, I, I, I, I, I, I, I, I, I, I, I, I);
        try {
            copyImage =
                    h(
                            "GL43C",
                            "glCopyImageSubData",
                            V,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I);
            texSubImage =
                    h(
                            "GL45C",
                            "glTextureSubImage2D",
                            V,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            I,
                            java.nio.ByteBuffer.class);
        } catch (Throwable t) {
            copyImage = null;
            texSubImage = null;
        }
        clear = h("GL11C", "glClear", V, I);
        depthMask = h("GL11C", "glDepthMask", V, Z);
    }

    private static final int GL_TEXTURE_2D = 3553,
            GL_RGBA8 = 32856,
            GL_COLOR_ATTACHMENT0 = 36064,
            GL_COLOR_BUFFER_BIT = 16384,
            GL_NEAREST = 9728,
            GL_SYNC_GPU_COMMANDS_COMPLETE = 37143,
            GL_FRAMEBUFFER = 36160,
            GL_BLEND = 3042,
            GL_DEPTH_TEST = 2929,
            GL_CULL_FACE = 2884,
            GL_SCISSOR_TEST = 3089,
            GL_TRIANGLES = 4,
            GL_TEXTURE0 = 33984,
            GL_FRAGMENT_SHADER = 35632,
            GL_VERTEX_SHADER = 35633,
            GL_COMPILE_STATUS = 35713,
            GL_LINK_STATUS = 35714,
            GL_TEXTURE_MIN_FILTER = 10241,
            GL_TEXTURE_MAG_FILTER = 10240,
            GL_TEXTURE_WRAP_S = 10242,
            GL_TEXTURE_WRAP_T = 10243,
            GL_CLAMP_TO_EDGE = 33071,
            GL_DEPTH_BUFFER_BIT = 256,
            GL_LESS = 513,
            GL_DEPTH_ATTACHMENT = 36096,
            GL_DEPTH_STENCIL_ATTACHMENT = 33306,
            GL_RENDERBUFFER = 36161,
            GL_DEPTH_COMPONENT24 = 33190;

    private static final class Slot {
        long seqFull;
        int tex, worldTex, worldFbo, copyFbo;
        int presFbo, presFboTex;
        int w, h;
        int bw, bh, om;
        final int[] vrect = new int[4];
        long fence;
        boolean busy, worldValid;
        float yaw, pitch, fov;
        double rawX, rawY;
        int hud, idx, seq;
        long publishedAt;
        int depthTex;
        boolean depthValid, mats;
        final float[] mv = new float[16], pj = new float[16];
        double vx, vy, vz;
        float td;
        long t0, tf;
        final float[] entMin = new float[ENT_MAX * 3],
                entMax = new float[ENT_MAX * 3],
                entVel = new float[ENT_MAX * 3];
        int entCount;
        final Object[] entRef = new Object[ENT_MAX];
        final double[] entPos = new double[ENT_MAX * 3];
        final float[] entYaw = new float[ENT_MAX * 2],
                entCtr = new float[ENT_MAX * 3],
                entNeck = new float[ENT_MAX];
        final float[] entItemT = new float[ENT_MAX], entHover = new float[ENT_MAX];
        double camX, camY, camZ;
        Object camRef;
        int atlasTex, lightTex;
        boolean turnable;
        boolean gui, curValid;
        int guiScale,
                guiMouseX,
                guiMouseY,
                slotN,
                curOffX,
                curOffY,
                curSize,
                curFbo,
                curTex,
                curDepth,
                curFboSize;
        final int[] slotXY = new int[2 * 192];
        final int[] tipTex = new int[192], tipW = new int[192], tipH = new int[192];
        boolean heldNone;
        int guiW, guiH, btnN;
        final int[] btnRect = new int[4 * 64], btnTex = new int[64];
        boolean field, fieldBar, fieldEcho, sliderDrag, panValid;
        int fieldX, fieldY, fieldLimit, fieldFont, sliderX, sliderY, sliderW;
        long keyMark, fieldSince;
        Object sliderOpt;
        Atlas atlas;
        boolean terrainValid;
        boolean entSkipped;
        int[] skippedIds = new int[0];
        boolean realTerrain;
        dev.apex.terrain.Terrain.Snap terrainSnap;
        double tx, ty, tz;
        final float[] tMv = new float[16], tPj = new float[16];
        final int[] lyColor = new int[LAYER_MAX],
                lyDepth = new int[LAYER_MAX],
                lyFbo = new int[LAYER_MAX];
        final long[] lyAt = new long[LAYER_MAX];
        final double[] lyCam = new double[LAYER_MAX * 3];
        int lyCount;
        long shownAt;
        final HitchShadow.Parts parts = new HitchShadow.Parts();
        final Tableau.Shadow[] shadow = new Tableau.Shadow[ENT_MAX];
        final FogSnap fog = new FogSnap();
        final HitchShadow.WorldSnap world = new HitchShadow.WorldSnap();
        final HitchWorld.Chests chests = new HitchWorld.Chests();
        final HitchWorld.Decor decor = new HitchWorld.Decor();
        int handTex, handFbo;
        final int[] handLay = new int[LAYER_MAX], handLayFbo = new int[LAYER_MAX];
        int handLayDepth, handLayN;
        boolean handValid, bobOn;
        float bobWalk, bobWalkPrev, bobAmt, bobAmtPrev;
        int rainColor, rainDepth, rainFbo;
        boolean rainValid, snow;
    }

    static final class FogSnap {
        boolean on;
        int mode = 9729;
        float start, end = 1.0F, density, r, g, b;
    }

    private static final int N = 20;
    private static final int ENT_MAX = 48;
    private static final int LAYER_MAX = 8;
    private static int sigBuf;
    private static java.nio.ByteBuffer sigMap;
    private static final java.lang.invoke.VarHandle SIG =
            MethodHandles.byteBufferViewVarHandle(int[].class, java.nio.ByteOrder.nativeOrder());
    private static final java.nio.ByteBuffer SEQ =
            java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder());
    private static int seqNext = 1;
    private static int numTex;
    private static long seqFullNext = 1L, sigDoneFull;
    private static final Slot[] RING = new Slot[N];
    private static int ringW, ringH, ringM, cur;

    static int depthFormat() {
        return depthFmt;
    }

    private static Slot directSlot;
    private static long directFrame = -1L;

    static int directWorld(int fw, int fh) {
        if (!active || depthFmt == 0 || depthBroken) {
            return 0;
        }
        try {
            final Slot s = drawSlot();
            if (s == null || s.bw != fw || s.bh != fh || s.depthTex == 0 || s.worldFbo == 0) {
                return 0;
            }
            directSlot = s;
            directFrame = frameNo;
            return s.worldFbo;
        } catch (Throwable t) {
            return 0;
        }
    }

    static int directDepth() {
        final Slot s = directSlot;
        return s == null ? 0 : s.depthTex;
    }

    private static final Object LOCK = new Object();
    private static Slot latest;
    private static Slot pending;
    private static final java.util.ArrayList<Slot> OLDER = new java.util.ArrayList<Slot>();

    private static void dropSlot(Slot x) {
        if (x.fence != 0L) {
            try {
                GL32C.glDeleteSync(x.fence);
            } catch (Throwable ignored) {
            }
            x.fence = 0L;
        }
    }

    private static boolean sigDone(Slot x) {
        return sigMap == null || (int) SIG.getVolatile(sigMap, x.idx * 4) == x.seq;
    }

    private static Slot choose(Slot cur) {
        synchronized (LOCK) {
            if (latest == null) {
                return cur;
            }
            final java.util.ArrayList<Slot> l = new java.util.ArrayList<Slot>();
            if (cur != null) {
                l.add(cur);
            }
            l.addAll(OLDER);
            l.add(latest);
            int pick = -1;
            for (int i = l.size() - 1; i >= 0; i--) {
                if (sigDone(l.get(i))) {
                    pick = i;
                    break;
                }
            }
            if (pick < 0) {
                pick = 0;
            }
            if (cur != null && pick == 0) {
                return cur;
            }
            final Slot c = l.get(pick);
            for (int j = 0; j < pick; j++) {
                final Slot x = l.get(j);
                if (x == cur) {
                    synchronized (x) {
                        x.busy = false;
                    }
                } else {
                    dropSlot(x);
                }
            }
            OLDER.clear();
            for (int j = pick + 1; j < l.size() - 1; j++) {
                OLDER.add(l.get(j));
            }
            latest = pick < l.size() - 1 ? l.get(l.size() - 1) : null;
            synchronized (c) {
                c.busy = true;
            }
            return c;
        }
    }

    private static volatile boolean grabbed;
    private static double readX, readY;
    private static float fovNow = 70.0F;

    private static volatile long hitches, longestNs, hitchStart;

    public static boolean ownsWindow() {
        return active;
    }

    public static void grabbed(boolean g) {
        grabbed = g;
    }

    public static void mouseRead() {
        if (active) {
            readX = RawMouse.x();
            readY = RawMouse.y();
        }
    }

    public static void fov(float f) {
        fovNow = f;
    }

    public static boolean vsync(boolean on) {
        if (!active) {
            return false;
        }
        vsyncWanted = on ? 1 : 0;
        return true;
    }

    private static Runnable[] shared, hidden;
    private static volatile boolean wantBound, bound, dead;
    private static volatile long lastSwapAt, publishedSince;
    private static volatile java.util.concurrent.CountDownLatch ack;

    public static void afterUpdate(Object display) {
        if (failed || !ApexConfig.hitchless) {
            return;
        }
        if (++updates < 120) {
            return;
        }
        try {
            if (!active) {
                if (!tried) {
                    tried = true;
                    if (!build(display)) {
                        failed = true;
                    }
                    return;
                }
                final java.util.concurrent.CountDownLatch up = startUp;
                if (up != null) {
                    if (up.getCount() > 0L) {
                        if (System.nanoTime() - startedAt > 5_000_000_000L) {
                            failed = true;
                        }
                        return;
                    }
                    startUp = null;
                    if (!startOk) {
                        failed = true;
                        return;
                    }
                    presenter = starting;
                    RawMouse.start();
                }
                enter();
            }
        } catch (Throwable e) {
            failed = true;
            active = false;
            try {
                surface.makeCurrent();
            } catch (Throwable ignored) {
            }
            Apex.LOG.warn("Hitchless: off, the game presents as before ({})", e.toString());
        }
    }

    private static boolean build(Object display) throws Throwable {
        if (!com.mojang.blaze3d.platform.GLX.useFbo()) {
            return false;
        }
        surface = dev.apex.gl.PylonGl.surface(display);
        if (surface == null) {
            return false;
        }
        x11Win = surface.x11Window();
        RawMouse.gameWindow = x11Win;
        link();
        shared = surface.sharedContext();
        if (shared == null) {
            surface.makeCurrent();
            return false;
        }
        Runnable[] clockCtx = null;
        try {
            clockCtx = surface.sharedContext();
        } catch (Throwable ignored) {
        }
        hidden = surface.hiddenBinding();
        surface.makeCurrent();
        if (clockCtx != null) {
            GpuClock.start(clockCtx);
        }
        if (hidden == null) {
            return false;
        }
        final boolean[] ok = new boolean[1];
        final java.util.concurrent.CountDownLatch up = new java.util.concurrent.CountDownLatch(1);
        startedAt = System.nanoTime();
        final Thread t =
                new Thread(
                        () -> {
                            try {
                                shared[0].run();
                                ok[0] = initPresent();
                                shared[1].run();
                            } catch (Throwable e) {
                                Apex.LOG.warn(
                                        "Hitchless: the window's context could not start: {}",
                                        e.toString());
                            }
                            startOk = ok[0];
                            up.countDown();
                            if (!ok[0]) {
                                return;
                            }
                            try {
                                loop();
                            } catch (Throwable e) {
                                Apex.LOG.warn(
                                        "Hitchless: the present thread stopped; the game takes the window back",
                                        e);
                                dead = true;
                            } finally {
                                try {
                                    if (bound) {
                                        shared[1].run();
                                        bound = false;
                                    }
                                } catch (Throwable ignored) {
                                }
                                final java.util.concurrent.CountDownLatch l = ack;
                                if (l != null) {
                                    l.countDown();
                                }
                            }
                        },
                        "Nyxel-Hitchless");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        starting = t;
        startUp = up;
        t.start();
        return true;
    }

    private static volatile boolean startOk;
    private static volatile java.util.concurrent.CountDownLatch startUp;
    private static Thread starting;
    private static long startedAt;

    private static void enter() throws Throwable {
        hidden[0].run();
        if (!ask(true)) {
            surface.makeCurrent();
            throw new IllegalStateException("the present thread did not take the window");
        }
        lastSwapAt = System.nanoTime();
        publishedSince = 0;
        dead = false;
        active = true;
    }

    private static boolean ask(boolean take) throws InterruptedException {
        final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        ack = l;
        wantBound = take;
        final Thread t = presenter;
        if (t != null) {
            LockSupport.unpark(t);
        }
        return l.await(1, java.util.concurrent.TimeUnit.SECONDS) && bound == take;
    }

    private static void takeBack(String why) {
        active = false;
        failed = true;
        synchronized (LOCK) {
            latest = null;
            OLDER.clear();
        }
        pending = null;
        try {
            surface.makeCurrent();
        } catch (Throwable ignored) {
        }
        Apex.LOG.warn("Hitchless: off ({}), the game presents as before", why);
    }

    public static boolean makeCurrent() {
        if (!active || hidden == null) {
            return false;
        }
        hidden[0].run();
        return true;
    }

    private static final dev.apex.gl.FrameFence.Signal SIGNAL =
            new dev.apex.gl.FrameFence.Signal() {
                @Override
                public long pending() {
                    final Slot p = pending;
                    return active && p != null && sigMap != null ? p.seqFull : 0L;
                }

                @Override
                public long done() {
                    final java.nio.ByteBuffer m = sigMap;
                    if (m == null) {
                        return sigDoneFull;
                    }
                    for (int i = 0; i < N; i++) {
                        final Slot x = RING[i];
                        if (x != null
                                && x.seqFull > sigDoneFull
                                && (int) SIG.getVolatile(m, x.idx * 4) == x.seq) {
                            sigDoneFull = x.seqFull;
                        }
                    }
                    return sigDoneFull;
                }
            };

    public static void shutdown() {
        GpuClock.stop();
        final boolean was = active;
        active = false;
        dev.apex.gl.FrameFence.signal = null;
        try {
            if (was) {
                ask(false);
            }
        } catch (Throwable ignored) {
        }
        stop = true;
        final Thread t = presenter;
        if (t != null) {
            LockSupport.unpark(t);
            try {
                t.join(1000L);
            } catch (InterruptedException ignored) {
            }
        }
        if (was) {
            try {
                surface.makeCurrent();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void rebuild(RenderTarget rt) throws Throwable {
        pinned = null;
        for (int i = 0; i < N; i++) {
            final Slot s = RING[i];
            if (s != null) {
                final long until = System.nanoTime() + 100_000_000L;
                while (System.nanoTime() < until) {
                    synchronized (s) {
                        if (!s.busy) {
                            break;
                        }
                    }
                    Thread.onSpinWait();
                }
                dev.apex.gl.Del.texture(s.tex);
                dev.apex.gl.Del.texture(s.worldTex);
                if (s.depthTex != 0) {
                    dev.apex.gl.Del.texture(s.depthTex);
                }
                for (int j = 0; j < LAYER_MAX; j++) {
                    if (s.lyFbo[j] != 0) {
                        dev.apex.gl.Del.texture(s.lyColor[j]);
                        dev.apex.gl.Del.texture(s.lyDepth[j]);
                        GL30C.glDeleteFramebuffers(s.lyFbo[j]);
                    }
                    if (s.handLayFbo[j] != 0) {
                        dev.apex.gl.Del.texture(s.handLay[j]);
                        GL30C.glDeleteFramebuffers(s.handLayFbo[j]);
                    }
                }
                if (s.handLayDepth != 0) {
                    GL30C.glDeleteRenderbuffers(s.handLayDepth);
                }
                for (int t : new int[] {s.rainColor, s.rainDepth, s.handTex}) {
                    if (t != 0) {
                        dev.apex.gl.Del.texture(t);
                    }
                }
                for (int f : new int[] {s.rainFbo, s.handFbo}) {
                    if (f != 0) {
                        GL30C.glDeleteFramebuffers(f);
                    }
                }
                RING[i] = null;
            }
        }
        synchronized (LOCK) {
            latest = null;
            OLDER.clear();
        }
        ringW = rt.width;
        ringH = rt.height;
        ringM = Overscan.margin(ringH);
        findDepth(rt.frameBufferId);
        if (sigBuf == 0) {
            sigBuf = (int) GL45C.glCreateBuffers();
            GL45C.glNamedBufferStorage(sigBuf, N * 4L, 0x1 | 0x40 | 0x80);
            sigMap =
                    ((java.nio.ByteBuffer)
                                    GL45C.glMapNamedBufferRange(
                                            sigBuf, 0L, N * 4L, 0x1 | 0x40 | 0x80))
                            .order(java.nio.ByteOrder.nativeOrder());
        }
        if (numTex == 0 && copyImage != null && texSubImage != null) {
            try {
                final int t = (int) GL45C.glCreateTextures(3553);
                GL45C.glTextureStorage2D(t, 1, GL_RGBA8, 64, 64);
                final java.nio.ByteBuffer nums =
                        java.nio.ByteBuffer.allocateDirect(64 * 64 * 4)
                                .order(java.nio.ByteOrder.nativeOrder());
                for (int i = 0; i < 4096; i++) {
                    nums.putInt(i * 4, i + 1);
                }
                texSubImage.invoke(t, 0, 0, 0, 64, 64, 6408, 5121, nums);
                numTex = t;
            } catch (Throwable t) {
                numTex = 0;
            }
        }
        dev.apex.gl.FrameFence.signal = SIGNAL;
        for (int i = 0; i < N; i++) {
            final Slot s = new Slot();
            s.idx = i;
            s.tex = tex(ringH + 1);
            s.copyFbo = fboOf(s.tex, 0);
            s.bw = ringW + 2 * ringM;
            s.bh = ringH + 2 * ringM;
            s.om = ringM;
            s.worldTex = newTex(GL_RGBA8, s.bw, s.bh);
            s.worldFbo = fboOf(s.worldTex, 0);
            if (depthFmt != 0 && !depthBroken) {
                s.depthTex = newTex(depthFmt, s.bw, s.bh);
                GL45C.glTextureParameteri(s.depthTex, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                GL45C.glTextureParameteri(s.depthTex, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                GL45C.glNamedFramebufferTexture(s.worldFbo, depthAttach, s.depthTex, 0);
            }
            s.w = ringW;
            s.h = ringH;
            RING[i] = s;
            if (!ringChecked) {
                checkFb("copy", s.copyFbo);
                checkFb("world", s.worldFbo);
            }
        }
        cur = 0;
        if (!ringChecked) {
            ringChecked = true;
            check("ring");
        }
    }

    private static boolean ringChecked;

    private static void findDepth(int fbo) {
        depthFmt = 0;
        try {
            final int type =
                    (int)
                            GL45C.glGetNamedFramebufferAttachmentParameteri(
                                    fbo, GL_DEPTH_ATTACHMENT, 0x8CD0);
            final int name =
                    (int)
                            GL45C.glGetNamedFramebufferAttachmentParameteri(
                                    fbo, GL_DEPTH_ATTACHMENT, 0x8CD1);
            int fmt = 0;
            if (type == GL_RENDERBUFFER) {
                fmt = (int) GL45C.glGetNamedRenderbufferParameteri(name, 0x8D44);
            } else if (type == GL_TEXTURE_2D || type == 0x1702) {
                fmt = (int) GL45C.glGetTextureLevelParameteri(name, 0, 0x1003);
            }
            if (fmt == 0x1902) {
                fmt = GL_DEPTH_COMPONENT24;
            } else if (fmt == 0x84F9) {
                fmt = 0x88F0;
            }
            if (fmt == 0x81A5
                    || fmt == 0x81A6
                    || fmt == 0x81A7
                    || fmt == 0x8CAC
                    || fmt == 0x88F0
                    || fmt == 0x8CAD) {
                depthFmt = fmt;
                depthAttach =
                        fmt == 0x88F0 || fmt == 0x8CAD
                                ? GL_DEPTH_STENCIL_ATTACHMENT
                                : GL_DEPTH_ATTACHMENT;
            }
            GL11C.glGetError();
        } catch (Throwable t) {
        }
    }

    public static volatile long turnedTotal;

    private static int tex(int height) throws Throwable {
        final int t = newTex(GL_RGBA8, ringW, height);
        GL45C.glTextureParameteri(t, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        GL45C.glTextureParameteri(t, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return t;
    }

    private static int errorsLogged;

    private static void check(String where) throws Throwable {
        final int e = (int) GL11C.glGetError();
        if (e != 0 && errorsLogged < 20) {
            errorsLogged++;
            Apex.LOG.warn(
                    "Hitchless: GL error 0x{} at {} ({})",
                    Integer.toHexString(e),
                    where,
                    Thread.currentThread().getName());
        }
    }

    private static void checkFb(String what, int fbo) throws Throwable {
        final int st = (int) GL45C.glCheckNamedFramebufferStatus(fbo, GL_FRAMEBUFFER);
        if (st != 36053 && errorsLogged < 20) {
            errorsLogged++;
            Apex.LOG.warn(
                    "Hitchless: {} framebuffer incomplete (0x{}) on {}",
                    what,
                    Integer.toHexString(st),
                    Thread.currentThread().getName());
        }
    }

    static boolean blitNamed(
            int read,
            int draw,
            int x0,
            int y0,
            int x1,
            int y1,
            int dx0,
            int dy0,
            int dx1,
            int dy1,
            int mask) {
        if (blit == null) {
            return false;
        }
        try {
            dev.apex.gl.LazyState.sync();
            blit.invoke(read, draw, x0, y0, x1, y1, dx0, dy0, dx1, dy1, mask, GL_NEAREST);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static long fenceBehind;
    private static int fenceTick;

    private static Slot frameSlot;
    private static boolean frameSlotChosen;

    private static Slot drawSlot() {
        if (frameSlotChosen) {
            return frameSlot;
        }
        frameSlotChosen = true;
        frameSlot = null;
        for (int k = 0; k < N; k++) {
            final Slot n = RING[(cur + k) % N];
            if (n == pinned) {
                continue;
            }
            synchronized (n) {
                if (n.busy) {
                    continue;
                }
            }
            synchronized (LOCK) {
                if (latest == n || OLDER.contains(n)) {
                    continue;
                }
            }
            cur = (cur + k + 1) % N;
            dropSlot(n);
            frameSlot = n;
            return n;
        }
        return null;
    }

    private static float tickDelta;
    private static double lastPx, lastPy, lastPz, velX, velY, velZ;
    private static long lastPosAt;
    private static int depthFmt, depthAttach, depthChecks;
    private static boolean depthBroken;

    public static void tickDelta(float t) {
        tickDelta = t;
    }

    public static void worldBeforeHand() {
        capture(true);
    }

    public static void worldDone() {
        if (active && worldFrame != frameNo && passSkip != frameNo) {
            capture(false);
        }
        if (active && worldFrame == frameNo) {
            try {
                final net.minecraft.client.Minecraft mc =
                        net.minecraft.client.Minecraft.getInstance();
                final RenderTarget rt = mc.getRenderTarget();
                final Slot s = drawSlot();
                if (s != null && mc.screen == null && rt.width == s.w && rt.height == s.h) {
                    if (s.handFbo == 0) {
                        s.handTex = newTex(GL_RGBA8, s.w, s.h);
                        s.handFbo = fboOf(s.handTex, 0);
                    }
                    blit.invoke(
                            rt.frameBufferId,
                            s.handFbo,
                            0,
                            0,
                            s.w,
                            s.h,
                            0,
                            0,
                            s.w,
                            s.h,
                            GL_COLOR_BUFFER_BIT,
                            GL_NEAREST);
                    s.handValid = s.bobOn;
                }
            } catch (Throwable t) {
                Apex.LOG.warn("Hitchless: the hand layer is off after an error", t);
            }
        }
    }

    private static final double[] entDist = new double[ENT_MAX];
    private static Object[] lastRefs = new Object[0];

    static final class TickSnap {
        long at;
        float partial;
        Object cam;
        final double[] camPos = new double[6];
        Object[] refs;
        int[] ids, pkt;
        double[] pos;
        float[] yaw;
    }

    private static volatile TickSnap tickSnap;

    public static void tickSnap(float partial) {
        if (!active) {
            return;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final net.minecraft.entity.Entity cam = mc.getCamera();
            if (cam == null || mc.world == null) {
                return;
            }
            final TickSnap t = new TickSnap();
            t.at = System.nanoTime();
            t.partial = partial;
            t.cam = cam;
            t.camPos[0] = cam.prevTickX;
            t.camPos[1] = cam.prevTickY;
            t.camPos[2] = cam.prevTickZ;
            t.camPos[3] = cam.x;
            t.camPos[4] = cam.y;
            t.camPos[5] = cam.z;
            final Object[] refs = lastRefs;
            t.refs = refs;
            t.pos = new double[refs.length * 6];
            t.yaw = new float[refs.length * 4];
            t.ids = new int[refs.length];
            t.pkt = new int[refs.length * 3];
            PacketTrack.gameThread(Thread.currentThread());
            for (int i = 0; i < refs.length; i++) {
                if (!(refs[i] instanceof net.minecraft.entity.Entity en)) {
                    continue;
                }
                t.ids[i] = en.getNetworkId();
                t.pkt[i * 3] = en.packetX;
                t.pkt[i * 3 + 1] = en.packetY;
                t.pkt[i * 3 + 2] = en.packetZ;
                t.pos[i * 6] = en.prevTickX;
                t.pos[i * 6 + 1] = en.prevTickY;
                t.pos[i * 6 + 2] = en.prevTickZ;
                t.pos[i * 6 + 3] = en.x;
                t.pos[i * 6 + 4] = en.y;
                t.pos[i * 6 + 5] = en.z;
                if (en == mc.player && cam == en) {
                    System.arraycopy(t.camPos, 0, t.pos, i * 6, 6);
                }
                if (en instanceof net.minecraft.entity.living.LivingEntity le) {
                    t.yaw[i * 4] = le.prevBodyYaw;
                    t.yaw[i * 4 + 1] = le.bodyYaw;
                    t.yaw[i * 4 + 2] = le.prevHeadYaw;
                    t.yaw[i * 4 + 3] = le.headYaw;
                } else {
                    t.yaw[i * 4] = t.yaw[i * 4 + 2] = en.prevYaw;
                    t.yaw[i * 4 + 1] = t.yaw[i * 4 + 3] = en.yaw;
                }
            }
            tickSnap = t;
        } catch (Throwable ignored) {
        }
    }

    private static double lerpOn(double prev, double cur, double p) {
        return prev + (cur - prev) * p;
    }

    private static float wrapDeg(float d) {
        d %= 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        }
        if (d < -180.0F) {
            d += 360.0F;
        }
        return d;
    }

    private static void gatherEntities(
            net.minecraft.client.Minecraft mc,
            net.minecraft.entity.Entity cam,
            Slot s,
            double px,
            double py,
            double pz,
            double td) {
        int n = 0;
        java.util.Arrays.fill(s.entItemT, Float.NaN);
        if (mc.world != null) {
            final java.util.List<?> list = mc.world.entities;
            for (int i = 0, size = list.size(); i < size; i++) {
                final Object o = list.get(i);
                if (!(o instanceof net.minecraft.entity.Entity en) || o == cam) {
                    continue;
                }
                if (en.removed) {
                    continue;
                }
                final double mx = en.x - en.prevTickX,
                        my = en.y - en.prevTickY,
                        mz = en.z - en.prevTickZ;
                final double ex = en.prevTickX + mx * td,
                        ey = en.prevTickY + my * td,
                        ez = en.prevTickZ + mz * td;
                final double d =
                        (ex - px) * (ex - px) + (ey - py) * (ey - py) + (ez - pz) * (ez - pz);
                if (d > 64.0 * 64.0) {
                    continue;
                }
                int at;
                if (n < ENT_MAX) {
                    at = n++;
                } else {
                    at = 0;
                    for (int k = 1; k < ENT_MAX; k++) {
                        if (entDist[k] > entDist[at]) {
                            at = k;
                        }
                    }
                    if (entDist[at] <= d) {
                        continue;
                    }
                }
                entDist[at] = d;
                final net.minecraft.util.math.Box b = en.getShape();
                final double ox = ex - en.x, oy = ey - en.y, oz = ez - en.z;
                final int j = at * 3;
                s.entMin[j] = (float) (b.minX + ox - px - 0.15);
                s.entMin[j + 1] = (float) (b.minY + oy - py + 0.02);
                s.entMin[j + 2] = (float) (b.minZ + oz - pz - 0.15);
                s.entMax[j] = (float) (b.maxX + ox - px + 0.15);
                s.entMax[j + 1] = (float) (b.maxY + oy - py + 0.6);
                s.entMax[j + 2] = (float) (b.maxZ + oz - pz + 0.15);
                s.entVel[j] = (float) (mx * 20.0);
                s.entVel[j + 1] = (float) (my * 20.0);
                s.entVel[j + 2] = (float) (mz * 20.0);
                s.entRef[at] = en;
                s.entPos[j] = ex;
                s.entPos[j + 1] = ey;
                s.entPos[j + 2] = ez;
                s.entCtr[j] = (float) (ex - px);
                s.entCtr[j + 1] = (float) (ey - py);
                s.entCtr[j + 2] = (float) (ez - pz);
                s.entNeck[at] = (float) (ey - py + en.getEyeHeight() - 0.25);
                if (en instanceof net.minecraft.entity.living.LivingEntity le) {
                    s.entYaw[at * 2] = le.prevBodyYaw + (le.bodyYaw - le.prevBodyYaw) * (float) td;
                    s.entYaw[at * 2 + 1] =
                            le.prevHeadYaw + (le.headYaw - le.prevHeadYaw) * (float) td;
                } else {
                    s.entYaw[at * 2] =
                            s.entYaw[at * 2 + 1] = en.prevYaw + (en.yaw - en.prevYaw) * (float) td;
                }
                s.entItemT[at] = Float.NaN;
                if (en instanceof net.minecraft.entity.ItemEntity ie) {
                    s.entItemT[at] =
                            ((dev.apex.mixin.ItemEntityAgeAccessor) ie).nyxel$age() + (float) td;
                    s.entHover[at] = ie.hoverHeight;
                }
            }
        }
        for (int k = n; k < ENT_MAX; k++) {
            s.entRef[k] = null;
        }
        lastRefs = java.util.Arrays.copyOf(s.entRef, n);
        ReplayGame.gathered(s.entRef, n);
        if ((mc.world != null) && n < ENT_MAX) {
            final java.util.List<?> bes = mc.world.blockEntities;
            for (int i = 0, size = bes.size(); i < size && n < ENT_MAX; i++) {
                final Object o = bes.get(i);
                if (!(o instanceof net.minecraft.block.entity.BlockEntity)) {
                    continue;
                }
                final net.minecraft.util.math.BlockPos bp =
                        ((net.minecraft.block.entity.BlockEntity) o).getPos();
                final double bx = bp.getX() - px, by = bp.getY() - py, bz = bp.getZ() - pz;
                if (bx * bx + by * by + bz * bz > 32.0 * 32.0) {
                    continue;
                }
                final int j = n * 3;
                s.entMin[j] = (float) (bx - 0.05);
                s.entMin[j + 1] = (float) (by - 0.05);
                s.entMin[j + 2] = (float) (bz - 0.05);
                s.entMax[j] = (float) (bx + 1.05);
                s.entMax[j + 1] = (float) (by + 1.05);
                s.entMax[j + 2] = (float) (bz + 1.05);
                s.entVel[j] = s.entVel[j + 1] = s.entVel[j + 2] = 0.0F;
                s.entRef[n] = null;
                s.entCtr[j] = (float) (bx + 0.5);
                s.entCtr[j + 1] = (float) by;
                s.entCtr[j + 2] = (float) (bz + 0.5);
                n++;
            }
        }
        s.entCount = n;
    }

    private static long terrainSeen;
    private static Object worldSeen;
    private static volatile long worldAt;

    private static void captureTerrain(net.minecraft.client.Minecraft mc, Slot s) {
        s.terrainValid = false;
        try {
            s.realTerrain = false;
            final long drawn = dev.apex.terrain.Tap.drawn;
            if (drawn == terrainSeen && !FrameHold.heldThisFrame()) {
                return;
            }
            terrainSeen = drawn;
            final net.minecraft.client.render.texture.Texture atlas =
                    mc.getTextureManager()
                            .get(net.minecraft.client.render.texture.TextureAtlas.BLOCKS_LOCATION);
            final net.minecraft.client.render.texture.DynamicTexture light =
                    ((dev.apex.mixin.LightmapAccessor) mc.gameRenderer).nyxel$lightmap();
            if (atlas == null || light == null) {
                return;
            }
            s.atlasTex = atlas.getGlId();
            s.lightTex = light.getGlId();
            s.tx = dev.apex.terrain.Tap.camX;
            s.ty = dev.apex.terrain.Tap.camY;
            s.tz = dev.apex.terrain.Tap.camZ;
            System.arraycopy(dev.apex.terrain.Tap.MODEL_VIEW, 0, s.tMv, 0, 16);
            System.arraycopy(dev.apex.terrain.Tap.PROJECTION, 0, s.tPj, 0, 16);
            s.terrainSnap = HitchTerrain.snapshot();
            s.terrainValid = s.atlasTex != 0 && s.lightTex != 0 && s.terrainSnap != null;
            s.realTerrain = !BeamGame.drewThisFrame && !FrameHold.heldThisFrame();
            if (mc.world != worldSeen) {
                worldSeen = mc.world;
                PacketTrack.clear();
                worldAt = System.nanoTime();
            }
        } catch (Throwable t) {
            s.terrainValid = false;
        }
    }

    private static boolean pass;
    private static long passSince;

    private static double shownPeriodNs;

    private static double refreshPeriodNs() {
        final double v = Vblank.period();
        if (v > 0.0) {
            return v;
        }
        if (shownPeriodNs == 0.0) {
            double hz = Pacer.refreshHz();
            if (hz <= 0.0) {
                hz = desktopHz();
            }
            shownPeriodNs = 1.0e9 / (hz >= 24.0 && hz <= 1000.0 ? hz : 60.0);
        }
        return shownPeriodNs;
    }

    private static double desktopHz() {
        try {
            final Class<?> d = Class.forName("org.lwjgl.opengl.Display");
            final Object mode = d.getMethod("getDesktopDisplayMode").invoke(null);
            return (Integer) mode.getClass().getMethod("getFrequency").invoke(mode);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    private static void passUpdate(long gapNs, long now) {
        final double per = refreshPeriodNs();
        if (!(per > 0.0)) {
            pass = false;
            passSince = 0L;
            return;
        }
        if (gapNs > per * 0.75) {
            pass = false;
            passSince = 0L;
        } else if (gapNs < per * 0.5) {
            if (passSince == 0L) {
                passSince = now;
            } else if (!pass && now - passSince > 2_000_000_000L) {
                pass = true;
            }
        }
    }

    public static boolean passThrough() {
        return pass && active;
    }

    private static Slot pinned;
    private static int passCount;
    private static long passSkip = -1L;

    private static void capture(boolean beforeHand) {
        if (!active) {
            return;
        }
        if (pass && ++passCount % 4 != 0) {
            passSkip = frameNo;
            return;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.world == null) {
                return;
            }
            final RenderTarget rt = mc.getRenderTarget();
            if (RING[0] == null || rt.width != ringW || rt.height != ringH) {
                return;
            }
            final Slot s = drawSlot();
            if (s == null) {
                return;
            }
            s.turnable = grabbed && mc.screen == null && mc.getCamera() == mc.player;
            final boolean over =
                    beforeHand
                            && dev.apex.mc.FramePasses.worldActive()
                            && dev.apex.mc.FramePasses.worldWidth() == s.bw
                            && dev.apex.mc.FramePasses.worldHeight() == s.bh;
            final int srcFbo = over ? dev.apex.mc.FramePasses.worldFbo() : rt.frameBufferId;
            final int sw = over ? s.bw : s.w,
                    sh = over ? s.bh : s.h,
                    dx0 = over ? 0 : s.om,
                    dy0 = over ? 0 : s.om;
            final boolean direct =
                    over && srcFbo == s.worldFbo && directSlot == s && directFrame == frameNo;
            if (!direct) {
                blit.invoke(
                        srcFbo,
                        s.worldFbo,
                        0,
                        0,
                        sw,
                        sh,
                        dx0,
                        dy0,
                        dx0 + sw,
                        dy0 + sh,
                        GL_COLOR_BUFFER_BIT,
                        GL_NEAREST);
            }
            s.vrect[0] = dx0;
            s.vrect[1] = dy0;
            s.vrect[2] = dx0 + sw;
            s.vrect[3] = dy0 + sh;
            s.depthValid = false;
            if (direct) {
                s.depthValid = true;
            } else if (beforeHand && depthFmt != 0 && !depthBroken && s.depthTex != 0) {
                if (depthChecks < 3) {
                    GL11C.glGetError();
                }
                blit.invoke(
                        srcFbo,
                        s.worldFbo,
                        0,
                        0,
                        sw,
                        sh,
                        dx0,
                        dy0,
                        dx0 + sw,
                        dy0 + sh,
                        GL_DEPTH_BUFFER_BIT,
                        GL_NEAREST);
                if (depthChecks < 3) {
                    depthChecks++;
                    final int e = (int) GL11C.glGetError();
                    if (e != 0) {
                        depthBroken = true;
                    }
                }
                s.depthValid = !depthBroken;
            }
            final java.nio.FloatBuffer mv = dev.apex.mixin.CameraMatrixAccessor.nyxel$modelView();
            final java.nio.FloatBuffer pj = dev.apex.mixin.CameraMatrixAccessor.nyxel$projection();
            for (int i = 0; i < 16; i++) {
                s.mv[i] = mv.get(i);
                s.pj[i] = pj.get(i);
            }
            s.mats =
                    Math.abs(s.pj[11] + 1.0F) < 1.0e-3F
                            && Math.abs(s.pj[15]) < 1.0e-3F
                            && s.pj[0] > 0.0F
                            && s.pj[5] > 0.0F;
            if (over && s.mats && !Overscan.check(s.pj[5] / s.pj[0], s.bw / (double) s.bh)) {
                s.mats = false;
            }
            final net.minecraft.entity.Entity e = mc.getCamera();
            final long now = System.nanoTime();
            if (e != null) {
                final double td = tickDelta;
                final double px = e.prevTickX + (e.x - e.prevTickX) * td,
                        py = e.prevTickY + (e.y - e.prevTickY) * td,
                        pz = e.prevTickZ + (e.z - e.prevTickZ) * td;
                final double dt = (now - lastPosAt) / 1.0e9;
                final double dx = px - lastPx, dy = py - lastPy, dz = pz - lastPz;
                if (lastPosAt == 0L
                        || dt > 0.2
                        || dt <= 0.0
                        || dx * dx + dy * dy + dz * dz > 64.0) {
                    velX = velY = velZ = 0.0;
                } else if (dt > 2.0e-4) {
                    final double a = Math.min(1.0, dt / 0.03);
                    velX += (dx / dt - velX) * a;
                    velY += (dy / dt - velY) * a;
                    velZ += (dz / dt - velZ) * a;
                }
                lastPx = px;
                lastPy = py;
                lastPz = pz;
                lastPosAt = now;
                s.camX = px;
                s.camY = py;
                s.camZ = pz;
                s.camRef = e;
                gatherEntities(mc, e, s, px, py, pz, td);
                final double mx = e.x - e.prevTickX, my = e.y - e.prevTickY, mz = e.z - e.prevTickZ;
                if (mx * mx + my * my + mz * mz < 64.0) {
                    velX = mx * 20.0;
                    velY = my * 20.0;
                    velZ = mz * 20.0;
                } else {
                    velX = velY = velZ = 0.0;
                }
            } else {
                s.entCount = 0;
            }
            s.vx = velX;
            s.vy = velY;
            s.vz = velZ;
            s.td = tickDelta;
            s.t0 = now;
            final TickSnap tsNow = tickSnap;
            s.tf = tsNow != null && now - tsNow.at < 1_000_000_000L ? tsNow.at : now;
            captureTerrain(mc, s);
            s.lyCount = lySlot == s ? lyN : 0;
            s.handLayN = handLaySlot == s ? handLayDone : 0;
            handLaySlot = null;
            handLayDone = 0;
            if (System.nanoTime() - fireUvAt > 1_000_000_000L) {
                fireUvAt = System.nanoTime();
                try {
                    final net.minecraft.client.render.texture.TextureAtlas atlas =
                            mc.getBlocksAtlas();
                    final net.minecraft.client.render.texture.TextureAtlasSprite
                            f0 = atlas.getSprite("minecraft:blocks/fire_layer_0"),
                            f1 = atlas.getSprite("minecraft:blocks/fire_layer_1");
                    HitchShadow.fireSprites(
                            new float[] {
                                f0.getUMin(),
                                f0.getVMin(),
                                f0.getUMax(),
                                f0.getVMax(),
                                f1.getUMin(),
                                f1.getVMin(),
                                f1.getUMax(),
                                f1.getVMax()
                            });
                } catch (Throwable ignored) {
                }
            }
            HitchShadow.snapWorld(mc, s.world, s.entRef, s.entCount);
            final TickSnap tsA = tickSnap;
            if (tsA != null) {
                HitchShadow.snapAnims(mc, tsA.at - (long) (tsA.partial * 50_000_000.0));
            }
            HitchWorld.snapChests(mc, s.chests, tickDelta);
            HitchWorld.snapDecor(mc, s.decor, tickDelta, s.camX, s.camY, s.camZ);
            HitchWorld.snapHud(mc);
            s.handValid = false;
            s.bobOn = false;
            if (e instanceof net.minecraft.entity.living.player.PlayerEntity
                    && mc.options.viewBobbing
                    && mc.options.perspective == 0) {
                final net.minecraft.entity.living.player.PlayerEntity pl =
                        (net.minecraft.entity.living.player.PlayerEntity) e;
                s.bobWalk = pl.horizontalVelocity;
                s.bobWalkPrev = pl.prevHorizontalSpeed;
                s.bobAmt = pl.strideDistance;
                s.bobAmtPrev = pl.prevStrideDistance;
                s.bobOn = true;
            }
            s.rainValid = rainSlot == s && rainDone;
            if (s.rainValid) {
                try {
                    final net.minecraft.util.math.BlockPos cp =
                            new net.minecraft.util.math.BlockPos(s.camX, s.camY, s.camZ);
                    s.snow = mc.world.getBiome(cp).getTemperature(cp) < 0.15F;
                } catch (Throwable ignored) {
                    s.snow = false;
                }
            }
            rainSlot = null;
            rainDone = false;
            if (!partsTouched) {
                s.parts.valid = false;
                s.parts.lvc = 0;
                s.parts.lnb = 0;
            }
            partsTouched = false;
            s.entSkipped = ReplayGame.endFrame();
            s.skippedIds = ReplayGame.lastSkipped();
            for (int i = 0; i < ENT_MAX; i++) {
                s.shadow[i] =
                        (i < s.entCount) && s.entRef[i] instanceof net.minecraft.entity.Entity
                                ? Tableau.shadowOf(
                                        (net.minecraft.entity.Entity) s.entRef[i], tickDelta)
                                : null;
            }
            try {
                s.fog.on = dev.apex.terrain.Fog.fogEnabled();
                s.fog.mode = dev.apex.terrain.Fog.fogMode();
                s.fog.start = dev.apex.terrain.Fog.fogStart();
                s.fog.end = dev.apex.terrain.Fog.fogEnd();
                s.fog.density = dev.apex.terrain.Fog.fogDensity();
                final dev.apex.mixin.GameRendererLightInvoker gr =
                        (dev.apex.mixin.GameRendererLightInvoker) mc.gameRenderer;
                s.fog.r = gr.nyxel$fogRed();
                s.fog.g = gr.nyxel$fogGreen();
                s.fog.b = gr.nyxel$fogBlue();
            } catch (Throwable ignored) {
                s.fog.on = false;
            }
            lySlot = null;
            lyN = 0;
            s.worldValid = true;
            worldFrame = frameNo;
        } catch (Throwable t) {
            off(t);
        }
    }

    public static boolean present(RenderTarget rt, int vw, int vh) {
        if (!active) {
            return false;
        }
        gameThread = Thread.currentThread();
        final long gNow = System.nanoTime();
        if (lastPresentAt != 0L && gNow - lastPresentAt < 250_000_000L) {
            gameGapNs += (gNow - lastPresentAt - gameGapNs) * 0.1;
        }
        passUpdate(lastPresentAt == 0L ? Long.MAX_VALUE : gNow - lastPresentAt, gNow);
        lastPresentAt = gNow;
        if (dead) {
            takeBack("the present thread stopped");
            return false;
        }
        if (publishedSince > 30 && System.nanoTime() - lastSwapAt > 500_000_000L) {
            takeBack("no picture was put up for half a second");
            return false;
        }
        try {
            if (RING[0] == null
                    || rt.width != ringW
                    || rt.height != ringH
                    || Overscan.margin(rt.height) != ringM) {
                rebuild(rt);
            }
            final Slot s = drawSlot();
            frameSlotChosen = false;
            if (s == null) {
                frameNo++;
                return true;
            }
            blit.invoke(
                    rt.frameBufferId,
                    s.copyFbo,
                    0,
                    0,
                    s.w,
                    s.h,
                    0,
                    0,
                    s.w,
                    s.h,
                    GL_COLOR_BUFFER_BIT,
                    GL_NEAREST);
            if (frameNo < 3) {
                check("frame copy");
            }
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final net.minecraft.entity.Entity cam = mc.getCamera();
            s.yaw = cam != null ? cam.yaw : 0.0F;
            s.pitch = cam != null ? cam.pitch : 0.0F;
            s.fov = fovNow;
            s.rawX = readX;
            s.rawY = readY;
            s.hud = dev.apex.mc.FramePasses.hudTexture();
            s.gui = guiThis;
            s.curValid = guiThis && guiCur;
            if (guiThis) {
                s.guiScale = guiScale;
                s.guiMouseX = guiMouseX;
                s.guiMouseY = guiMouseY;
                s.slotN = guiSlotN;
                System.arraycopy(guiSlots, 0, s.slotXY, 0, guiSlotN * 2);
                s.curOffX = guiCurOffX;
                s.curOffY = guiCurOffY;
                System.arraycopy(guiTipTex, 0, s.tipTex, 0, guiSlotN);
                System.arraycopy(guiTipW, 0, s.tipW, 0, guiSlotN);
                System.arraycopy(guiTipH, 0, s.tipH, 0, guiSlotN);
                s.heldNone = guiHeldNone;
                s.guiW = guiW;
                s.guiH = guiH;
                s.btnN = guiBtnN;
                s.field = fField;
                s.fieldBar = fBar;
                s.fieldEcho = fEcho;
                s.fieldX = fX;
                s.fieldY = fY;
                s.fieldLimit = fLimit;
                s.fieldFont = fFont;
                s.atlas = fAtlas;
                s.keyMark = RawMouse.consumed();
                s.fieldSince = fSince;
                s.sliderDrag = sDrag;
                s.sliderX = sX;
                s.sliderY = sY;
                s.sliderW = sW;
                s.sliderOpt = sOpt;
                System.arraycopy(guiBtnRect, 0, s.btnRect, 0, guiBtnN * 4);
                System.arraycopy(guiBtnTex, 0, s.btnTex, 0, guiBtnN);
            }
            s.panValid = panFrame == frameNo;
            if (!guiThis) {
                s.field = false;
                s.sliderDrag = false;
            }
            guiThis = false;
            guiCur = false;
            guiSlotN = 0;
            guiBtnN = 0;
            fField = false;
            sDrag = false;
            retireOld();
            if (mc.world == null || worldFrame != frameNo) {
                s.worldValid = false;
            }
            if (s.worldValid) {
                pinned = s;
            }
            final long full = seqFullNext++;
            s.seqFull = full;
            if (numTex != 0) {
                final int v = (int) ((full - 1L) % 4096L) + 1;
                s.seq = v;
                copyImage.invoke(
                        numTex,
                        3553,
                        0,
                        (v - 1) & 63,
                        (v - 1) >> 6,
                        0,
                        s.tex,
                        3553,
                        0,
                        0,
                        s.h,
                        0,
                        1,
                        1,
                        1);
            } else {
                final int seq = seqNext++;
                if (seqNext == 0) {
                    seqNext = 1;
                }
                s.seq = seq;
                SEQ.putInt(0, seq);
                GL44C.glClearTexSubImage(s.tex, 0, 0, s.h, 0, 1, 1, 1, 6408, 5121, SEQ);
            }
            GL15C.glBindBuffer(35051, sigBuf);
            GL45C.glGetTextureSubImage(
                    s.tex, 0, 0, s.h, 0, 1, 1, 1, 6408, 5121, 4, (long) (s.idx * 4));
            GL15C.glBindBuffer(35051, 0);
            s.fence = 0L;
            for (int h = 0; h < 4; h++) {
                histIdx[h] = histIdx[h + 1];
                histSeq[h] = histSeq[h + 1];
            }
            histIdx[4] = s.idx;
            histSeq[4] = s.seq;
            histN++;
            pending = s;
            frameNo++;
            return true;
        } catch (Throwable t) {
            off(t);
            return false;
        }
    }

    private static long frameNo, worldFrame = -1;

    private static final long FLUSH_GAP_NS = 2_000_000L;
    public static boolean frameSkipped;
    private static volatile long pickupDueSetAt;
    private static long renderStartNs, lastRealNs;
    private static double realCostNs = 1_000_000.0;

    private static long readyFrames;
    private static final int[] histIdx = new int[5], histSeq = new int[5];
    private static int histN;
    private static long gateSince;
    private static long dueAge;

    public static boolean skipFrame() {
        final long wait = FramePacing.waitNs(active, dead, lastSkipNs, System.nanoTime());
        if (wait > 60_000L) {
            LockSupport.parkNanos(wait - 40_000L);
        }
        while (wait > 0L && System.nanoTime() < lastSkipNs + FramePacing.MIN_GAP_NS) {
            Thread.onSpinWait();
        }
        final long now = System.nanoTime();
        lastSkipNs = now;
        renderStartNs = now;
        final int why = skipWhy(now);
        if (why == 0 || why == 8 || why == 9) {
            frameSkipped = true;
            return true;
        }
        return false;
    }

    private static double stX, stY, stZ, stYaw, stPitch;
    private static long stAt, stDigestE, stDigestL, stDigestB, stTerrain, stTime;
    private static boolean stQuiet;

    public static boolean staticDrop(float f) {
        if ((!active) || dead || readyFrames < 600) {
            return false;
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final net.minecraft.entity.Entity c = mc.getCamera();
        if (mc.world == null || mc.screen != null || c == null) {
            stAt = 0L;
            stQuiet = false;
            return false;
        }
        final double x = c.prevTickX + (c.x - c.prevTickX) * f,
                y = c.prevTickY + (c.y - c.prevTickY) * f,
                z = c.prevTickZ + (c.z - c.prevTickZ) * f;
        final double yaw = c.prevYaw + (c.yaw - c.prevYaw) * f,
                pitch = c.prevPitch + (c.pitch - c.prevPitch) * f;
        final long now = System.nanoTime();
        final long wt = mc.world.getTime();
        final boolean camSame =
                stAt != 0L && x == stX && y == stY && z == stZ && yaw == stYaw && pitch == stPitch;
        final double period =
                Vblank.ready() && Vblank.period() > 0.0 ? Vblank.period() : 1.0e9 / 60.0;
        final boolean draw;
        if (!camSame) {
            draw = true;
        } else if (stQuiet) {
            if (Quiet.terrainSeq != stTerrain) {
                draw = true;
            } else if (wt != stTime) {
                draw = true;
            } else {
                draw = now - stAt >= 50_000_000L;
            }
        } else {
            draw = now - stAt >= (long) Math.max(4_000_000.0, Math.min(16_700_000.0, period));
        }
        if (!draw) {
            frameSkipped = true;
            LockSupport.parkNanos(500_000L);
            return true;
        }
        final int fl = Quiet.take(mc);
        final long de = Legion.takeDigest(),
                dl = LabelGpu.takeDigest(),
                db = BeBatch.takeDigest() * 31L + ChestBatch.takeDigest();
        boolean q =
                camSame
                        && de == stDigestE
                        && dl == stDigestL
                        && db == stDigestB
                        && fl == 0
                        && Quiet.terrainSeq == stTerrain;
        if (stAt != 0L) {
            for (int i = 4; i <= 9; i++) {}
        }
        stQuiet = q;
        stDigestE = de;
        stDigestL = dl;
        stDigestB = db;
        stTerrain = Quiet.terrainSeq;
        stTime = wt;
        stX = x;
        stY = y;
        stZ = z;
        stYaw = yaw;
        stPitch = pitch;
        stAt = now;
        return false;
    }

    private static int skipWhy(long now) {
        if ((!active) || dead) {
            return 1;
        }
        if (readyFrames < 600) {
            return 6;
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.world == null || mc.screen != null) {
            return 2;
        }
        final int hd = 5 - Math.max(2, Math.min(5, ApexConfig.gateDepth));
        if (histN >= 5 - hd
                && sigMap != null
                && (int) SIG.getVolatile(sigMap, histIdx[hd] * 4) != histSeq[hd]) {
            if (gateSince == 0L) {
                gateSince = now;
            }
            if (now - gateSince < 8_000_000L) {
                return 8;
            }
            histN = 0;
        }
        gateSince = 0L;
        if (!ApexConfig.hitchlessFrameGen && !(Vblank.ready() && Vblank.period() > 0.0)) {
            return 7;
        }
        final long due = pickupDueNs;
        dueAge = now - pickupDueSetAt;
        if (due == 0L || now > due || dueAge > 100_000_000L) {
            return 3;
        }
        if (now - lastRealNs > 6_000_000L) {
            return 5;
        }
        if (due - now <= (long) (realCostNs * 2.5) + 500_000L) {
            final Slot w = latest;
            if (w != null && now - w.publishedAt < 1_000_000L) {
                return 9;
            }
            return 4;
        }
        return 0;
    }

    private static long lastSkipNs;
    private static double frameIntervalNs = 1_000_000.0;
    private static long lastFrameNs;
    private static volatile long pickupDueNs;
    private static volatile long pickupGapNs = FLUSH_GAP_NS;
    private static long lastDue;
    private static long lastFlushNs;
    private static volatile boolean unflushed;

    public static void flushIfPending() {
        if (unflushed) {
            unflushed = false;
            try {
                GL11C.glFlush();
                lastFlushNs = System.nanoTime();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void flushAndPublish() {
        final Slot s = pending;
        if (!active || s == null) {
            return;
        }
        pending = null;
        final long rn = System.nanoTime();
        lastRealNs = rn;
        if (renderStartNs != 0L && rn - renderStartNs > 0L && rn - renderStartNs < 20_000_000L) {
            realCostNs += ((rn - renderStartNs) - realCostNs) * 0.1;
        }
        try {
            final long fn = System.nanoTime();
            if (lastFrameNs != 0L) {
                final long iv = Math.min(fn - lastFrameNs, 20_000_000L);
                frameIntervalNs += (iv - frameIntervalNs) * 0.1;
            }
            lastFrameNs = fn;
            if (dev.apex.gl.FrameFence.fencedNow()) {
                lastFlushNs = fn;
                unflushed = false;
            } else if (fn - lastFlushNs >= pickupGapNs
                    || fn + (long) (frameIntervalNs * 1.25) >= pickupDueNs) {
                GL11C.glFlush();
                lastFlushNs = fn;
                unflushed = false;
            } else {
                unflushed = true;
            }
            synchronized (LOCK) {
                final Slot old = latest;
                if (old != null && old != s) {
                    OLDER.add(old);
                    while (OLDER.size() > 3) {
                        dropSlot(OLDER.remove(0));
                    }
                }
                s.publishedAt = System.nanoTime();
                latest = s;
                publishedSince++;
                readyFrames++;
            }
            final Thread t = presenter;
            if (t != null) {
                LockSupport.unpark(t);
            }
        } catch (Throwable t) {
            off(t);
        }
    }

    private static void off(Throwable t) {
        Apex.LOG.warn(
                "Hitchless: stopped after an error on the game thread, the game presents as before",
                t);
        failed = true;
        shutdown();
    }

    private static int uMEntCtr, uMEntRot, uMUseFlow, uMFlowK, uMRainFall, uMPj11;
    private static int uLShift, uLEase, uLBsize, uLOff, uLVrect, uMVrect, uTVrect, uSOff, uSVrect;
    private static int vao,
            progLate,
            uLM,
            uLTan,
            uLSize,
            uLMode,
            progMesh,
            uMIvp,
            uMW,
            uMDelta,
            uMGridW,
            uMStep,
            uMSize,
            uMEntCount,
            uMEntMin,
            uMEntMax,
            uMEntVel,
            uMTSec,
            uMMv0,
            uMLayer,
            uMDilate;
    private static boolean meshOk;

    private static final String VS =
            "#version 150\n"
                    + "void main() { vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }\n";
    private static final String FS =
            "#version 150\n"
                    + "uniform sampler2D frame; uniform sampler2D world; uniform sampler2D warped;\n"
                    + "uniform mat3 M; uniform vec2 tanHalf; uniform vec2 size; uniform int mode; uniform float shiftPx; uniform int ease;\n"
                    + "uniform vec2 bsize; uniform vec2 off; uniform vec4 vrect;\n"
                    + "uniform sampler2D handT; uniform int handOn; uniform vec2 handShift; uniform sampler2D handL; uniform int handLOn;\n"
                    + "uniform vec4 chatRect; uniform float chatShift; uniform vec4 erase0; uniform vec4 erase1; uniform vec2 center; uniform float keepR;\n"
                    + "out vec4 color;\n"
                    + "bool inR(vec2 p, vec4 r) { return p.x >= r.x && p.x < r.z && p.y >= r.y && p.y < r.w; }\n"
                    + "bool dif(vec3 a, vec3 b) { return any(greaterThan(abs(a - b), vec3(0.5 / 255.0))); }\n"
                    + "vec3 turned() {\n"
                    + "  vec2 q = gl_FragCoord.xy + off;\n"
                    + "  vec2 ndc = q / bsize * 2.0 - 1.0;\n"
                    + "  vec3 d0 = M * vec3(ndc * tanHalf, -1.0);\n"
                    + "  if (d0.z > -1e-4) return vec3(0.0);\n"
                    + "  vec2 p = ((d0.xy / -d0.z) / tanHalf * 0.5 + 0.5) * bsize;\n"
                    + "  if (ease != 0) {\n"
                    + "    vec2 d = p - q;\n"
                    + "    vec2 e = vec2(d.x < 0.0 ? q.x - vrect.x : vrect.z - q.x, d.y < 0.0 ? q.y - vrect.y : vrect.w - q.y);\n"
                    + "    vec2 w = clamp(e / max(2.0 * abs(d), vec2(1.0)), 0.0, 1.0);\n"
                    + "    p = q + d * w;\n"
                    + "  }\n"
                    + "  ivec2 tp = ivec2(clamp(p, vrect.xy, vrect.zw - 1.0));\n"
                    + "  return mode == 6 ? texelFetch(warped, tp, 0).rgb : texelFetch(world, tp, 0).rgb;\n"
                    + "}\n"
                    + "void main() {\n"
                    + "  if (mode == 3) { color = vec4(turned(), 1.0); return; }\n"
                    + "  ivec2 p = ivec2(gl_FragCoord.xy);\n"
                    + "  ivec2 q = ivec2(gl_FragCoord.xy + off);\n"
                    + "  ivec2 ph = p; bool hud = true;\n"
                    + "  if (chatShift > 0.0 && inR(vec2(p), chatRect)) { ph = p - ivec2(0, int(chatShift)); if (float(ph.y) < chatRect.y) hud = false; }\n"
                    + "  if ((inR(vec2(p), erase0) || inR(vec2(p), erase1)) && length(vec2(p) - center) > keepR) hud = false;\n"
                    + "  vec3 f = texelFetch(frame, ph, 0).rgb;\n"
                    + "  vec3 w = texelFetch(world, q, 0).rgb;\n"
                    + "  if (handLOn != 0) {\n"
                    + "    if (hud && dif(f, texelFetch(handT, ph, 0).rgb)) { color = vec4(f, 1.0); return; }\n"
                    + "    vec4 hl = texelFetch(handL, p, 0);\n"
                    + "    if (hl.a > 0.004) {\n"
                    + "      vec3 under = mode == 2 ? texelFetch(warped, q, 0).rgb : turned();\n"
                    + "      color = vec4(hl.a > 0.99 ? hl.rgb : hl.rgb + under * (1.0 - hl.a), 1.0); return;\n"
                    + "    }\n"
                    + "  } else if (handOn != 0) {\n"
                    + "    if (hud && dif(f, texelFetch(handT, ph, 0).rgb)) { color = vec4(f, 1.0); return; }\n"
                    + "    ivec2 hp = clamp(p - ivec2(handShift), ivec2(0), ivec2(size) - 1);\n"
                    + "    vec3 hh = texelFetch(handT, hp, 0).rgb;\n"
                    + "    if (dif(hh, texelFetch(world, hp + ivec2(off), 0).rgb)) { color = vec4(hh, 1.0); return; }\n"
                    + "  } else if (hud && dif(f, texelFetch(world, ph + ivec2(off), 0).rgb)) { color = vec4(f, 1.0); return; }\n"
                    + "  if (mode == 5) { color = vec4(texelFetch(world, ivec2(clamp(vec2(q) - vec2(shiftPx, 0.0), vrect.xy, vrect.zw - 1.0)), 0).rgb, 1.0); return; }\n"
                    + "  color = vec4(mode == 2 ? texelFetch(warped, q, 0).rgb : turned(), 1.0);\n"
                    + "}\n";
    private static final String VS_MESH =
            "#version 150\n"
                    + "uniform sampler2D depthT; uniform mat4 IVP; uniform mat4 W; uniform mat4 MV0; uniform vec3 delta; uniform int gridW;"
                    + " uniform float stepPx; uniform vec2 size; uniform int layer; uniform float dilatePx; uniform vec4 vrect;\n"
                    + "uniform sampler2D flowT; uniform int useFlow; uniform float flowK;\n"
                    + "uniform int entCount; uniform vec3 entMin[48]; uniform vec3 entMax[48]; uniform vec3 entVel[48]; uniform vec3 entCtr[48]; uniform vec3 entRot[48]; uniform float tSec;\n"
                    + "out vec2 uvV; out float zV; out float boxV; out float shV;\n"
                    + "uniform float rainFall; uniform float pj11;\n"
                    + "void main() {\n"
                    + "  int q = gl_VertexID / 6; int c = gl_VertexID - q * 6;\n"
                    + "  int gx = q - (q / gridW) * gridW; int gy = q / gridW;\n"
                    + "  int ox = (c == 1 || c == 3 || c == 4) ? 1 : 0;\n"
                    + "  int oy = (c == 2 || c == 4 || c == 5) ? 1 : 0;\n"
                    + "  vec2 pix = vrect.xy + min(vec2(float(gx + ox), float(gy + oy)) * stepPx, vrect.zw - vrect.xy);\n"
                    + "  ivec2 tp = clamp(ivec2(pix), ivec2(vrect.xy), ivec2(vrect.zw) - 1);\n"
                    + "  float d = texelFetch(depthT, tp, 0).r;\n"
                    + "  vec2 src = pix;\n"
                    + "  if (layer == 0) {\n"
                    + "    for (int i = 0; i < 12; i++) {\n"
                    + "      vec2 dir = vec2(cos(float(i) * 0.5235988), sin(float(i) * 0.5235988));\n"
                    + "      for (int j = 1; j <= 2; j++) {\n"
                    + "        ivec2 qi = clamp(ivec2(pix + dir * dilatePx * 0.5 * float(j)), ivec2(vrect.xy), ivec2(vrect.zw) - 1);\n"
                    + "        float dq = texelFetch(depthT, qi, 0).r;\n"
                    + "        if (dq > d) { d = dq; src = vec2(qi) + 0.5; }\n"
                    + "      }\n"
                    + "    }\n"
                    + "  }\n"
                    + "  uvV = clamp(src / size, vec2(0.0), vec2(1.0));\n"
                    + "  vec4 v = IVP * vec4(pix / size * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);\n"
                    + "  vec3 rel = v.xyz / v.w;\n"
                    + "  zV = -(MV0 * vec4(rel, 1.0)).z;\n"
                    + "  vec3 move = vec3(0.0); boxV = 0.0;\n"
                    + "  for (int i = 0; i < entCount; i++) {\n"
                    + "    if (all(greaterThanEqual(rel, entMin[i])) && all(lessThanEqual(rel, entMax[i]))) {\n"
                    + "      vec3 q = rel - entCtr[i];\n"
                    + "      float a = q.y > entRot[i].z ? entRot[i].y : entRot[i].x;\n"
                    + "      if (rel.y > entMax[i].y - 0.58) a = 0.0;\n"
                    + "      float c = cos(a), s = sin(a);\n"
                    + "      vec3 r = vec3(c * q.x + s * q.z, q.y, -s * q.x + c * q.z);\n"
                    + "      move = (r - q) + entVel[i] * tSec; boxV = 1.0; break;\n"
                    + "    }\n"
                    + "  }\n"
                    + "  gl_Position = W * vec4(rel + move - delta, 1.0);\n"
                    + "  if (layer == 3) gl_Position.z -= 0.0005 * gl_Position.w;\n"
                    + "  shV = layer == 4 ? rainFall * 0.5 * pj11 / max(zV, 0.05) : 0.0;\n"
                    + "  if (useFlow != 0) {\n"
                    + "    vec2 o = texelFetch(flowT, ivec2(src / 16.0), 0).xy * 2.0;\n"
                    + "    vec2 m = -o * flowK; float l = length(m); if (l > 64.0) m *= 64.0 / l;\n"
                    + "    gl_Position.xy += m / size * 2.0 * gl_Position.w;\n"
                    + "  }\n"
                    + "}\n";
    private static final String GS_MESH =
            "#version 150\n"
                    + "layout(triangles) in; layout(triangle_strip, max_vertices = 3) out;\n"
                    + "in vec2 uvV[]; in float zV[]; in float boxV[]; in float shV[]; out vec2 uv; out float sh; uniform int layer;\n"
                    + "void main() {\n"
                    + "  if (layer == 2 && (boxV[0] < 0.5 || boxV[1] < 0.5 || boxV[2] < 0.5)) return;\n"
                    + "  if (layer == 1 || layer == 2) {\n"
                    + "    float lo = min(zV[0], min(zV[1], zV[2])), hi = max(zV[0], max(zV[1], zV[2]));\n"
                    + "    if (hi - lo > 0.3 && hi > lo * 1.08) return;\n"
                    + "  }\n"
                    + "  for (int i = 0; i < 3; i++) { gl_Position = gl_in[i].gl_Position; uv = uvV[i]; sh = shV[i]; EmitVertex(); }\n"
                    + "  EndPrimitive();\n"
                    + "}\n";
    private static final String FS_MESH =
            "#version 150\n"
                    + "uniform sampler2D world; uniform int layer; in vec2 uv; in float sh; out vec4 color;\n"
                    + "void main() { vec4 c = texture(world, layer == 4 ? vec2(uv.x, fract(uv.y + sh)) : uv);\n"
                    + "  if (layer == 3 || layer == 4) { if (c.a < 0.004) discard; color = c.a > 0.5 && layer == 3 ? vec4(c.rgb, 1.0) : c; }\n"
                    + "  else color = vec4(c.rgb, 1.0); }\n";

    private static int shader(int type, String src) throws Throwable {
        final int s = (int) GL20C.glCreateShader(type);
        GL20C.glShaderSource(s, (CharSequence) src);
        GL20C.glCompileShader(s);
        if ((int) GL20C.glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
            throw new IllegalStateException("shader: " + GL20C.glGetShaderInfoLog(s));
        }
        return s;
    }

    private static int program(String vs, String fs) throws Throwable {
        return program(vs, null, fs);
    }

    private static int program(String vs, String gs, String fs) throws Throwable {
        final int p = (int) GL20C.glCreateProgram();
        GL20C.glAttachShader(p, shader(GL_VERTEX_SHADER, vs));
        if (gs != null) {
            GL20C.glAttachShader(p, shader(0x8DD9, gs));
        }
        GL20C.glAttachShader(p, shader(GL_FRAGMENT_SHADER, fs));
        GL20C.glLinkProgram(p);
        if ((int) GL20C.glGetProgrami(p, GL_LINK_STATUS) == 0) {
            throw new IllegalStateException("program: " + GL20C.glGetProgramInfoLog(p));
        }
        return p;
    }

    private static boolean initPresent() {
        try {
            final Object caps =
                    Class.forName("org.lwjgl.opengl.GL").getMethod("getCapabilities").invoke(null);
            final boolean gl45 = caps.getClass().getField("OpenGL45").getBoolean(caps);
            final boolean gl32 = caps.getClass().getField("OpenGL32").getBoolean(caps);
            if (!gl45 || !gl32) {
                return false;
            }
            progLate = program(VS, FS);
            GL20C.glUseProgram(progLate);
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "frame"), 0);
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "world"), 1);
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "warped"), 2);
            uLM = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "M");
            uLTan = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "tanHalf");
            uLSize = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "size");
            uLMode = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "mode");
            uLShift = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "shiftPx");
            uLEase = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "ease");
            uLBsize = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "bsize");
            uLOff = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "off");
            uLVrect = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "vrect");
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "handT"), 4);
            uLHandOn = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "handOn");
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "handL"), 5);
            uLHandLOn = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "handLOn");
            uLHandShift = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "handShift");
            uLChatRect = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "chatRect");
            uLChatShift = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "chatShift");
            uLErase0 = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "erase0");
            uLErase1 = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "erase1");
            uLCenter = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "center");
            uLKeepR = (int) GL20C.glGetUniformLocation(progLate, (CharSequence) "keepR");
            GL20C.glUseProgram(0);
            try {
                progMesh = program(VS_MESH, GS_MESH, FS_MESH);
                GL20C.glUseProgram(progMesh);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "depthT"), 3);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "world"), 1);
                uMIvp = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "IVP");
                uMW = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "W");
                uMDelta = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "delta");
                uMGridW = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "gridW");
                uMStep = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "stepPx");
                uMSize = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "size");
                uMEntCount = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entCount");
                uMEntMin = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entMin");
                uMEntMax = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entMax");
                uMEntVel = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entVel");
                uMTSec = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "tSec");
                uMEntCtr = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entCtr");
                uMEntRot = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "entRot");
                uMMv0 = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "MV0");
                uMLayer = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "layer");
                uMDilate = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "dilatePx");
                uMVrect = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "vrect");
                uMRainFall = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "rainFall");
                uMPj11 = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "pj11");
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "flowT"), 5);
                uMUseFlow = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "useFlow");
                uMFlowK = (int) GL20C.glGetUniformLocation(progMesh, (CharSequence) "flowK");
                GL20C.glUseProgram(0);
                meshOk = true;
            } catch (Throwable t) {
                GL20C.glUseProgram(0);
            }
            vao = HitchVao.create();
            initGui();
            return true;
        } catch (Throwable t) {
            Apex.LOG.warn("Hitchless: the window's drawing could not be set up: {}", t.toString());
            return false;
        }
    }

    private static void loop() throws Throwable {
        Slot shown = null;
        long reportAt = System.nanoTime();
        boolean inHitch = false;
        while (!stop) {
            if (wantBound != bound) {
                if (wantBound) {
                    shared[0].run();
                    bound = true;
                } else {
                    shared[1].run();
                    bound = false;
                    shown = null;
                    inHitch = false;
                    final Slot h0 = held;
                    held = null;
                    flowFor = null;
                    if (h0 != null) {
                        synchronized (h0) {
                            h0.busy = false;
                        }
                    }
                }
                final java.util.concurrent.CountDownLatch l = ack;
                if (l != null) {
                    l.countDown();
                }
            }
            if (!bound) {
                LockSupport.parkNanos(50_000_000L);
                continue;
            }
            Slot s = choose(null);
            final int vs = vsyncWanted;
            if (vs >= 0) {
                vsyncWanted = -1;
                try {
                    surface.setVSyncEnabled(vs == 1);
                } catch (Throwable ignored) {
                }
            }
            final long now = System.nanoTime();
            long alignedNs = 0L;
            publishDue(now);
            if (s != null
                    && ApexConfig.hitchlessFrameGen
                    && Vblank.ready()
                    && Vblank.period() > 0.0
                    && !raceUsable(s)) {
                final long due = nextPickup(now, Vblank.period());
                if (due != pickupDueNs) {
                    final long d = due - lastDue;
                    pickupGapNs = d >= FLUSH_GAP_NS && d <= 20_000_000L ? d * 9 / 10 : FLUSH_GAP_NS;
                    lastDue = due;
                }
                pickupDueNs = due;
                pickupDueSetAt = System.nanoTime();
                while (!stop && System.nanoTime() < due) {
                    s = choose(s);
                    LockSupport.parkNanos(
                            Math.min(200_000L, Math.max(1L, due - System.nanoTime())));
                }
                alignedNs = System.nanoTime() - now;
            }
            if (s != null && alignedNs == 0L) {
                final long sp = presentSpacing();
                final long at = lastSwapAt + sp;
                while (sp > 0L && !stop && System.nanoTime() < at) {
                    s = choose(s);
                    LockSupport.parkNanos(Math.min(300_000L, Math.max(1L, at - System.nanoTime())));
                }
            }
            if (s != null) {
                final long spinUntil = System.nanoTime() + 300_000L,
                        until = spinUntil + 100_000_000L;
                while ((int) SIG.getVolatile(sigMap, s.idx * 4) != s.seq && !stop) {
                    final long t = System.nanoTime();
                    if (t >= until) {
                        break;
                    }
                    if (t < spinUntil) {
                        Thread.onSpinWait();
                    } else {
                        LockSupport.parkNanos(20_000L);
                    }
                }
                gap(now);
                if (s.presFbo == 0) {
                    s.presFbo = (int) GL45C.glCreateFramebuffers();
                }
                final long rf, swapAt;
                final boolean canRebuild =
                        (s.terrainValid && s.depthValid && s.mats && meshOk)
                                && s.worldValid
                                && (beamUse() || terrainTest == 1 && HitchTerrain.ready());
                ReplayGame.rebuildable(canRebuild);
                if (raceUsable(s) && race(s, true)) {
                    rf = (long) GL32C.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                    swapAt = raceStart;
                    lastSwapAt = System.nanoTime();
                } else {
                    raceLeave();
                    final double lw =
                            s.worldValid && s.turnable && grabbed && RawMouse.ok() && firstPerson()
                                    ? turnPixels(s)
                                    : 0.0;
                    if (s.entSkipped && !canRebuild) {
                        ReplayGame.cannot();
                    }
                    if (s.entSkipped && canRebuild
                            || (lw > lateLimitPx(s)
                                            && terrainTest == 1
                                            && s.terrainValid
                                            && s.depthValid
                                            && s.mats
                                            && meshOk)
                                    && HitchTerrain.ready()) {
                        draw(s, false);
                    } else if (lw >= 0.5) {
                        draw(s, true);
                    } else {
                        blitFrame(s);
                    }
                    if (presentChecks < 3 && s.presFboTex == s.tex) {
                        presentChecks++;
                        checkFb("present", s.presFbo);
                        check("present copy");
                    }
                    guiOverlay(s);
                    if (s.panValid && Double.isNaN(panRate) && panTries < 10) {
                        panoramaMeasure(s);
                    }
                    rf =
                            (fenceTick++ & 3) == 0
                                    ? (long) GL32C.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
                                    : 0L;
                    swapAt = System.nanoTime();
                    swapOut();
                    lastSwapAt = System.nanoTime();
                }
                if (BeamRace.front == 0) {
                    raceTest(s);
                }
                if ((ScanOut.state == 0
                                && Native.LINUX
                                && x11Win != 0L
                                && !s.gui
                                && s.worldValid
                                && grabbed)
                        && Vblank.ready()
                        && s.bw > 0
                        && worldAt != 0L
                        && System.nanoTime() - worldAt > 5_000_000_000L) {
                    ScanOut.init(x11Win, s.w, s.h, s.bw, s.bh, s.tex);
                }
                if ((terrainTest == 0)
                        && s.worldValid
                        && s.depthValid
                        && s.terrainValid
                        && s.mats
                        && meshOk
                        && HitchTerrain.ready()
                        && System.nanoTime() >= nextTestAt
                        && worldAt != 0L
                        && System.nanoTime() - worldAt > 10_000_000_000L
                        && !s.entSkipped) {
                    selfTest(s);
                }
                final long wasFence = rf != 0L ? fenceBehind : 0L;
                if (rf != 0L) {
                    fenceBehind = rf;
                }
                if (wasFence != 0L) {
                    GL32C.glClientWaitSync(wasFence, 1, 100_000_000L);
                    GL32C.glDeleteSync(wasFence);
                }
                Slot prevHeld = held;
                if (prevHeld != null && !inRing(prevHeld)) {
                    prevHeld = null;
                }
                held = s;
                if (prevHeld != null && prevHeld != s) {
                    if (ApexConfig.hitchlessFrameGen && flowWanted(prevHeld, s)) {
                        computeFlow(prevHeld, s);
                    } else {
                        flowFor = null;
                    }
                    beamSync();
                    if (s.realTerrain && System.nanoTime() >= nextVoxAt) {
                        voxRuns++;
                        nextVoxAt =
                                System.nanoTime()
                                        + ((voxRuns < 6) ? 3_000_000_000L : 30_000_000_000L);
                        voxelCheck(s);
                    }
                    synchronized (prevHeld) {
                        prevHeld.busy = false;
                    }
                }
                handoff(swapAt - s.publishedAt - alignedNs);
                publishedSince = 0;
                if (inHitch) {
                    inHitch = false;
                    final long d = now - hitchStart;
                    if (d > longestNs) {
                        longestNs = d;
                    }
                }
                s.shownAt = swapAt;
                HitchShadow.settleAtlas(s.atlasTex);
                shown = s;
            } else {
                final double period =
                        Vblank.ready() && Vblank.period() > 0.0 ? Vblank.period() : 1.0e9 / 60.0;
                final Slot pin = pinned;
                if (shown != null
                        && !shown.worldValid
                        && !shown.gui
                        && pin != null
                        && pin != shown
                        && pin.worldValid
                        && !pin.gui
                        && pin.w == shown.w
                        && pin.h == shown.h) {
                    shown = pin;
                }
                final boolean canTurn =
                        shown != null && shown.worldValid && (!shown.turnable || RawMouse.ok());
                final long age = shown == null ? 0L : now - shown.publishedAt;
                final double limit =
                        ApexConfig.hitchlessFrameGen
                                ? period * 0.5
                                : Math.max(period * 1.5, gapNs * 1.6);
                final boolean canGui = shown != null && shown.gui;
                if ((canTurn || canGui) && age > limit && age < 3_000_000_000L) {
                    if (!inHitch) {
                        inHitch = true;
                        hitchSerial++;
                        hitchStart = shown.publishedAt;
                        hitches++;
                    }
                    final long due = nextPickup(now, period);
                    while (!stop && System.nanoTime() < due) {
                        synchronized (LOCK) {
                            if (latest != null) {
                                break;
                            }
                        }
                        LockSupport.parkNanos(Math.min(250_000L, due - System.nanoTime()));
                    }
                    synchronized (LOCK) {
                        if (latest != null) {
                            continue;
                        }
                    }
                    synchronized (shown) {
                        shown.busy = true;
                    }
                    final boolean raced = canTurn && raceUsable(shown) && race(shown, false);
                    if (!raced) {
                        if (canTurn) {
                            raceLeave();
                            drawDue = due;
                            try {
                                HitchWorld.prepareHud(due);
                                draw(shown, false);
                                HitchWorld.drawHud(due);
                            } finally {
                                drawDue = 0L;
                            }
                        } else if (shown.panValid && !Double.isNaN(panRate)) {
                            drawPanorama(shown);
                        } else {
                            blitFrame(shown);
                        }
                    }
                    if (!raced) {
                        guiOverlay(shown);
                    }
                    if (shown == held) {
                        fenceWait(100_000_000L);
                    } else {
                        release(shown);
                    }
                    if (!raced) {
                        swapOut();
                    }
                    lastSwapAt = System.nanoTime();
                    turnedTotal++;
                } else {
                    LockSupport.parkNanos(1_000_000L);
                }
            }
            if (bound && lastNewAt != 0L && now - lastNewAt > 3_000_000_000L) {
                if (!stallSaid) {
                    stallSaid = true;
                    final Thread g = gameThread;
                    final StringBuilder b = new StringBuilder();
                    if (g != null) {
                        for (StackTraceElement e : g.getStackTrace()) {
                            b.append("\n    at ").append(e);
                        }
                    }
                    Apex.LOG.warn(
                            "Hitchless: the game thread has produced no frame for {} s ({}); its stack:{}",
                            (now - lastNewAt) / 1_000_000_000L,
                            g == null ? "unknown" : g.getState(),
                            b);
                }
            } else {
                stallSaid = false;
            }
            if (now - reportAt > 10_000_000_000L) {
                reportAt = now;
                hitches = longestNs = 0L;
            }
        }
    }

    private static int presentChecks;
    private static Slot held;
    private static volatile Thread gameThread;
    private static boolean stallSaid;
    private static double gapNs = 8_000_000.0;
    private static long lastNewAt;

    private static void gap(long now) {
        if (lastNewAt != 0L) {
            final double g = now - lastNewAt;
            if (g < 250_000_000.0) {
                gapNs += (g - gapNs) * (g > gapNs ? 0.01 : 0.1);
            }
        }
        lastNewAt = now;
    }

    private static void fenceWait(long ns) throws Throwable {
        final long f = (long) GL32C.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL32C.glClientWaitSync(f, 1, ns);
        GL32C.glDeleteSync(f);
    }

    private static void release(Slot s) throws Throwable {
        fenceWait(100_000_000L);
        synchronized (s) {
            s.busy = false;
        }
    }

    static volatile double handoffHi;

    private static void handoff(long took) {
        if (took <= 0L || took > 50_000_000L) {
            return;
        }
        final double h = handoffHi;
        handoffHi = h == 0.0 ? took : h + (took - h) * (took > h ? 0.05 : 0.002);
    }

    private static void publishDue(long now) {
        long due;
        if (Vblank.ready() && Vblank.period() > 0.0) {
            due = nextPickup(now, Vblank.period());
        } else if (lastNewAt != 0L && gapNs > 100_000.0 && gapNs < 50_000_000.0) {
            final long g = (long) gapNs;
            due = lastNewAt + g;
            if (due <= now) {
                due += ((now - due) / g + 1) * g;
            }
        } else {
            return;
        }
        pickupDueNs = due;
        pickupDueSetAt = System.nanoTime();
    }

    private static long nextPickup(long now, double period) {
        final long latch = ApexConfig.latchMicros * 1000L + 600_000L;
        if (Vblank.ready()) {
            final long v0 = Vblank.lastVblank();
            long n = (long) Math.ceil((now + latch - v0) / period);
            return v0 + (long) (n * period) - latch;
        }
        return now + (long) period;
    }

    private static long movementReleased(long since) {
        try {
            final net.minecraft.client.options.GameOptions o =
                    net.minecraft.client.Minecraft.getInstance().options;
            long last = 0L;
            for (net.minecraft.client.options.KeyBinding k :
                    new net.minecraft.client.options.KeyBinding[] {
                        o.forwardKey, o.backKey, o.leftKey, o.rightKey
                    }) {
                final int code = k.getKeyCode();
                if (code <= 0) {
                    return 0L;
                }
                if (RawMouse.isDown(code + 8)) {
                    return 0L;
                }
                last = Math.max(last, RawMouse.releasedAt(code + 8));
            }
            return last > since ? last : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static double turnPixels(Slot s) {
        final net.minecraft.client.options.GameOptions o =
                net.minecraft.client.Minecraft.getInstance().options;
        final float f = o.mouseSensitivity * 0.6F + 0.2F;
        final double k = f * f * f * 8.0 * 0.15;
        final double d =
                Math.max(
                        Math.abs((RawMouse.x() - s.rawX) * k),
                        Math.abs((RawMouse.y() - s.rawY) * k));
        final double ty = s.mats ? 1.0 / s.pj[5] : Math.tan(Math.toRadians(s.fov) / 2.0);
        return d * (s.bh / 2.0 / ty * Math.toRadians(1.0));
    }

    private static double lateLimitPx(Slot s) {
        return s.vrect[2] - s.vrect[0] > s.w ? Math.max(LATE_MAX_PX, s.om - 1.0) : LATE_MAX_PX;
    }

    private static boolean firstPerson() {
        try {
            return net.minecraft.client.Minecraft.getInstance().options.perspective == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static final double LATE_MAX_DEG = 4.0;
    private static final double LATE_MAX_PX = 3.0;

    private static int warpFbo, warpTex, warpDepth, warpW, warpH;

    private static void ensureWarp(int w, int h) throws Throwable {
        if (warpFbo != 0 && warpW == w && warpH == h) {
            return;
        }
        if (warpFbo != 0) {
            GL30C.glDeleteFramebuffers(warpFbo);
            dev.apex.gl.Del.texture(warpTex);
            dev.apex.gl.Del.texture(warpDepth);
        }
        warpTex = newTex(GL_RGBA8, w, h);
        warpDepth = newTex(GL_DEPTH_COMPONENT24, w, h);
        warpFbo = fboOf(warpTex, 0);
        GL45C.glNamedFramebufferTexture(warpFbo, GL_DEPTH_ATTACHMENT, warpDepth, 0);
        warpW = w;
        warpH = h;
        checkFb("moved picture", warpFbo);
    }

    private static void bindUnit(int unit, int tex) throws Throwable {
        GL13C.glActiveTexture(GL_TEXTURE0 + unit);
        GL11C.glBindTexture(GL_TEXTURE_2D, 0);
        GL11C.glBindTexture(GL_TEXTURE_2D, tex);
    }

    private static boolean beamNow;

    private static void draw(Slot s, boolean late) throws Throwable {
        final net.minecraft.client.options.GameOptions o =
                net.minecraft.client.Minecraft.getInstance().options;
        final float f = o.mouseSensitivity * 0.6F + 0.2F;
        final double k = f * f * f * 8.0 * 0.15;
        final double mxNow = RawMouse.x(), myNow = RawMouse.y();
        double dYaw = s.turnable ? (mxNow - s.rawX) * k : 0.0;
        double dPitch = s.turnable ? (myNow - s.rawY) * k * (o.invertMouseY ? -1.0 : 1.0) : 0.0;
        if (late) {
            final double tyc = s.mats ? 1.0 / s.pj[5] : Math.tan(Math.toRadians(s.fov) / 2.0);
            final double maxDeg =
                    Math.min(
                            LATE_MAX_DEG,
                            lateLimitPx(s) / (s.bh / 2.0 / tyc * Math.toRadians(1.0)));
            dYaw = Math.max(-maxDeg, Math.min(maxDeg, dYaw));
            dPitch = Math.max(-maxDeg, Math.min(maxDeg, dPitch));
        }
        final double yaw1 = s.yaw + dYaw;
        final double pitch1 = Math.max(-90.0, Math.min(90.0, s.pitch + dPitch));
        drawYaw = yaw1;
        drawPitch = pitch1;
        final double[] m =
                mul(
                        mul(rx(Math.toRadians(s.pitch)), ry(Math.toRadians(s.yaw - yaw1))),
                        rx(Math.toRadians(-pitch1)));
        final float[] cm = new float[9];
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                cm[c * 3 + r] = (float) m[r * 3 + c];
            }
        }
        double ty = Math.tan(Math.toRadians(s.fov) / 2.0), tx = ty * s.w / (double) s.h;
        if (s.mats) {
            tx = 1.0 / s.pj[0];
            ty = 1.0 / s.pj[5];
        }
        final boolean move = (!late && meshOk) && s.depthValid && s.mats;
        GL11C.glDisable(GL_BLEND);
        GL11C.glDisable(GL_DEPTH_TEST);
        GL11C.glDisable(GL_CULL_FACE);
        GL11C.glDisable(GL_SCISSOR_TEST);
        bindUnit(0, s.tex);
        bindUnit(1, s.worldTex);
        GL20C.glUseProgram(progLate);
        hudUniforms(s, false);
        GL20C.glUniformMatrix3fv(uLM, false, cm);
        GL20C.glUniform2f(uLTan, (float) tx, (float) ty);
        GL20C.glUniform2f(uLSize, (float) s.w, (float) s.h);
        GL20C.glUniform1i(uLEase, late ? 1 : 0);
        worldUniforms(s, true);
        GL30C.glBindVertexArray(vao);
        if (move) {
            ensureWarp(s.bw, s.bh);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, warpFbo);
            GL11C.glViewport(0, 0, s.bw, s.bh);
            worldUniforms(s, false);
            bandCut(s.om, s.bw);
            GL20C.glUniform1i(uLMode, 3);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            depthMask.invoke(true);
            clear.invoke(GL_DEPTH_BUFFER_BIT);
            GL11C.glEnable(GL_DEPTH_TEST);
            GL11C.glDepthFunc(GL_LESS);
            long nowC = System.nanoTime();
            int li = -1;
            if (drawDue != 0L && s.shownAt != 0L && drawDue > s.shownAt) {
                final double per =
                        Vblank.ready() && Vblank.period() > 0.0 ? Vblank.period() : 1.0e9 / 60.0;
                final long since = drawDue - s.shownAt;
                nowC = s.tf + since;
                final int j = (int) Math.round(since / per);
                if ((j >= 1) && j <= s.lyCount && Math.abs(since - j * per) < per * 0.3) {
                    li = j - 1;
                    nowC = s.lyAt[li];
                }
            }
            final double t = Math.min(0.5, Math.max(0.0, (nowC - s.tf) / 1.0e9));
            final double tickLeft = Math.max(0.0, (1.0 - s.td) / 20.0);
            final double tIn = Math.min(t, tickLeft);
            double tOut = t - tIn;
            if (s.turnable && RawMouse.keysOk()) {
                final long rel = movementReleased(s.t0);
                if (rel > 0L) {
                    tOut = Math.min(tOut, Math.max(0.0, (rel - s.t0) / 1.0e9 + 0.05 - tickLeft));
                }
            }
            final double[] rd = rot4(m);
            handNow = false;
            handSX = handSY = 0.0F;
            if (s.bobOn) {
                final double P0 = s.td, P1 = s.td + Math.max(0.0, (nowC - s.tf) * 20.0e-9);
                final double[] b0 = bob(s, P0), b1 = bob(s, P1);
                final double dx = b1[0] - b0[0], dy = b1[1] - b0[1];
                rd[12] = dx;
                rd[13] = dy;
                final double depth = 0.75;
                handSX = (float) (dx * (s.w / 2.0) * s.pj[0] / depth);
                handSY = (float) (dy * (s.h / 2.0) * s.pj[5] / depth);
                handNow = s.handValid;
            }
            final double[] mv = toD(s.mv), pj = toD(s.pj);
            final double[] w = mul4(pj, mul4(rd, mv));
            final double[] ivp = inv4(mul4(pj, mv));
            final double ra = Math.toRadians(dYaw * 0.5), ca = Math.cos(ra), sa = Math.sin(ra);
            final double hx = s.vx * ca - s.vz * sa, hz = s.vx * sa + s.vz * ca;
            double mX = s.vx * tIn + hx * tOut,
                    mY = s.vy * (tIn + tOut),
                    mZ = s.vz * tIn + hz * tOut;
            final TickSnap ts = tickSnap;
            double tsP = 0.0;
            if (ts != null && ts.at >= s.t0 - 2_000_000L && ts.cam == s.camRef) {
                tsP = Math.max(-1.0, ts.partial + (nowC - ts.at) * 20.0e-9);
                final double pin = Math.min(tsP, 1.0), past = Math.max(0.0, tsP - 1.0) / 20.0;
                double pastOut = past;
                if (s.turnable && RawMouse.keysOk()) {
                    final long rel = movementReleased(ts.at);
                    if (rel > 0L) {
                        pastOut =
                                Math.min(
                                        past,
                                        Math.max(
                                                0.0,
                                                (rel - ts.at) / 1.0e9
                                                        + 0.05
                                                        - (1.0 - ts.partial) / 20.0));
                    }
                }
                final double vxT = (ts.camPos[3] - ts.camPos[0]) * 20.0,
                        vzT = (ts.camPos[5] - ts.camPos[2]) * 20.0;
                final double hxT = vxT * ca - vzT * sa, hzT = vxT * sa + vzT * ca;
                mX = lerpOn(ts.camPos[0], ts.camPos[3], pin) - s.camX + hxT * pastOut;
                mY =
                        lerpOn(ts.camPos[1], ts.camPos[4], pin)
                                - s.camY
                                + (ts.camPos[4] - ts.camPos[1]) * 20.0 * pastOut;
                mZ = lerpOn(ts.camPos[2], ts.camPos[5], pin) - s.camZ + hzT * pastOut;
            }
            entMotion(s, ts, tsP, t);
            boolean real = false;
            float[] tMv1 = null;
            if ((ivp != null && s.terrainValid)
                    && (beamUse() || terrainTest == 1 && HitchTerrain.ready())) {
                tMv1 = toF(mul4(rd, toD(s.tMv)));
                HitchShadow.animateAtlas(s.atlasTex, nowC);
                HitchWorld.prepareBlocks();
                beamNow = false;
                final boolean useBeam = beamUse();
                if (useBeam) {
                    beamSync();
                }
                if (useBeam) {
                    beamNow = beamDraw(s, tMv1, s.tPj, s.tx + mX, s.ty + mY, s.tz + mZ, 0);
                    real = beamNow;
                }
                if (!beamNow && terrainTest == 1 && HitchTerrain.ready()) {
                    bindUnit(0, s.atlasTex);
                    bindUnit(1, s.lightTex);
                    real =
                            HitchTerrain.draw(
                                    s.terrainSnap,
                                    tMv1,
                                    s.tPj,
                                    s.tx + mX,
                                    s.ty + mY,
                                    s.tz + mZ,
                                    false,
                                    hitchSerial);
                    if (real) {
                        HitchWorld.drawBlocks(
                                mul4(rd, mv),
                                s.pj,
                                s.camX + mX,
                                s.camY + mY,
                                s.camZ + mZ,
                                s.fog,
                                s.lightTex,
                                s.atlasTex);
                    }
                }
                GL30C.glBindVertexArray(vao);
                GL11C.glEnable(GL_DEPTH_TEST);
                GL11C.glDepthFunc(GL_LESS);
                depthMask.invoke(true);
                GL11C.glDisable(GL_CULL_FACE);
            }
            if (ivp != null) {
                bindUnit(1, s.worldTex);
                bindUnit(3, s.depthTex);
                GL20C.glUseProgram(progMesh);
                GL20C.glUniformMatrix4fv(uMIvp, false, toF(ivp));
                GL20C.glUniformMatrix4fv(uMW, false, toF(w));
                GL20C.glUniform3f(uMDelta, (float) mX, (float) mY, (float) mZ);
                GL20C.glUniformMatrix4fv(uMMv0, false, s.mv);
                final int step = Math.max(2, Math.round(s.h / 540.0F));
                final int vw = s.vrect[2] - s.vrect[0], vh = s.vrect[3] - s.vrect[1];
                final int gw = (vw + step - 1) / step, gh = (vh + step - 1) / step;
                GL20C.glUniform1i(uMGridW, gw);
                GL20C.glUniform1f(uMStep, (float) step);
                GL20C.glUniform2f(uMSize, (float) s.bw, (float) s.bh);
                uniform4f(uMVrect, s.vrect[0], s.vrect[1], s.vrect[2], s.vrect[3]);
                GL20C.glUniform1f(uMTSec, 1.0F);
                GL20C.glUniform1i(uMEntCount, s.entCount);
                if (s.entCount > 0 && uMEntMin >= 0) {
                    GL20C.glUniform3fv(uMEntMin, s.entMin);
                    GL20C.glUniform3fv(uMEntMax, s.entMax);
                    GL20C.glUniform3fv(uMEntVel, entMove);
                    if (uMEntCtr >= 0) {
                        GL20C.glUniform3fv(uMEntCtr, s.entCtr);
                        GL20C.glUniform3fv(uMEntRot, entRot);
                    }
                }
                GL20C.glUniform1f(uMDilate, (float) (step * 4));
                final boolean flowOn = flowFor == s && flowDt > 0.0;
                GL20C.glUniform1i(uMUseFlow, flowOn ? 1 : 0);
                if (flowOn) {
                    bindUnit(5, flowFinal);
                    GL20C.glUniform1f(
                            uMFlowK,
                            (float) Math.min(1.5, Math.max(0.0, (nowC - s.tf) / 1.0e9 / flowDt)));
                }
                if (real && li >= 0) {
                    bindUnit(1, s.lyColor[li]);
                    bindUnit(3, s.lyDepth[li]);
                    GL20C.glUniform3f(
                            uMDelta,
                            (float) (s.camX + mX - s.lyCam[li * 3]),
                            (float) (s.camY + mY - s.lyCam[li * 3 + 1]),
                            (float) (s.camZ + mZ - s.lyCam[li * 3 + 2]));
                    GL20C.glUniform1i(uMEntCount, 0);
                    GL20C.glUniform1i(uMUseFlow, 0);
                    GL11C.glEnable(GL_BLEND);
                    GL11C.glBlendFunc(1, 0x0303);
                    GL11C.glDepthFunc(0x0203);
                    GL20C.glUniform1i(uMLayer, 3);
                    GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
                    GL11C.glDisable(GL_BLEND);
                    GL11C.glDepthFunc(GL_LESS);
                    HitchShadow.drawWorld(
                            s.world,
                            0,
                            shPos,
                            null,
                            mul4(rd, mv),
                            s.pj,
                            s.camX + mX,
                            s.camY + mY,
                            s.camZ + mZ,
                            s.fog,
                            s.lightTex,
                            s.atlasTex);
                    GL30C.glBindVertexArray(vao);
                    GL20C.glUseProgram(progMesh);
                } else if (real) {
                    final double[] rdmv = mul4(rd, mv);
                    boolean anyGone = false;
                    for (int i = 0; i < s.entCount; i++) {
                        shGone[i] =
                                s.entRef[i] instanceof net.minecraft.entity.Entity
                                        && PacketTrack.gone(
                                                ((net.minecraft.entity.Entity) s.entRef[i])
                                                        .getNetworkId());
                        anyGone |= shGone[i];
                    }
                    final int shadowed =
                            shadowEntities(
                                    s, rdmv, s.camX + mX, s.camY + mY, s.camZ + mZ, nowC, yaw1);
                    java.util.Arrays.fill(chestMoved, false);
                    final int chests =
                            HitchWorld.drawChests(
                                    s.chests,
                                    Math.max(0.0, (nowC - s.tf) * 20.0e-9),
                                    rdmv,
                                    s.pj,
                                    s.camX + mX,
                                    s.camY + mY,
                                    s.camZ + mZ,
                                    s.fog,
                                    s.lightTex,
                                    s.entMin,
                                    s.entMax,
                                    s.entCount,
                                    s.camX,
                                    s.camY,
                                    s.camZ,
                                    chestMoved);
                    final int decor =
                            HitchWorld.drawDecor(
                                    s.decor,
                                    Math.max(0.0, (nowC - s.tf) * 20.0e-9),
                                    rdmv,
                                    s.pj,
                                    s.camX + mX,
                                    s.camY + mY,
                                    s.camZ + mZ,
                                    s.fog,
                                    s.lightTex,
                                    s.entMin,
                                    s.entMax,
                                    s.entCount,
                                    s.camX,
                                    s.camY,
                                    s.camZ,
                                    chestMoved);
                    if (shadowed > 0 || anyGone || chests > 0 || decor > 0) {
                        System.arraycopy(s.entMin, 0, shMin, 0, s.entCount * 3);
                        for (int i = 0; i < s.entCount; i++) {
                            if (shGone[i] || chestMoved[i]) {
                                shMin[i * 3] = shMin[i * 3 + 1] = shMin[i * 3 + 2] = 1.0e9F;
                            } else if (shDrawn[i]) {
                                shMin[i * 3 + 1] = s.entMax[i * 3 + 1] - 0.58F;
                            }
                        }
                        GL20C.glUseProgram(progMesh);
                        GL20C.glUniform3fv(uMEntMin, shMin);
                        GL30C.glBindVertexArray(vao);
                        bindUnit(1, s.worldTex);
                        bindUnit(3, s.depthTex);
                        GL11C.glEnable(GL_DEPTH_TEST);
                        GL11C.glDepthFunc(GL_LESS);
                        depthMask.invoke(true);
                        GL11C.glDisable(GL_BLEND);
                        GL11C.glDisable(GL_CULL_FACE);
                    }
                    GL20C.glUniform1i(uMLayer, 2);
                    GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
                    if (shadowed == 0) {
                        for (int i = 0; i < s.entCount; i++) {
                            shPos[i * 3] = s.entPos[i * 3] + entMove[i * 3];
                            shPos[i * 3 + 1] = s.entPos[i * 3 + 1] + entMove[i * 3 + 1];
                            shPos[i * 3 + 2] = s.entPos[i * 3 + 2] + entMove[i * 3 + 2];
                        }
                    }
                    HitchShadow.drawWorld(
                            s.world,
                            s.entCount,
                            shPos,
                            shGone,
                            rdmv,
                            s.pj,
                            s.camX + mX,
                            s.camY + mY,
                            s.camZ + mZ,
                            s.fog,
                            s.lightTex,
                            s.atlasTex);
                    HitchShadow.drawParticles(
                            s.parts,
                            rdmv,
                            s.pj,
                            mX,
                            mY,
                            mZ,
                            Math.max(0.0, (nowC - s.tf) * 20.0e-9),
                            s.fog,
                            s.lightTex,
                            s.camX,
                            s.camY,
                            s.camZ);
                    GL30C.glBindVertexArray(vao);
                    GL20C.glUseProgram(progMesh);
                } else {
                    GL20C.glUniform1i(uMLayer, 1);
                    GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
                    GL20C.glUniform1i(uMLayer, 0);
                    GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
                    if (s.entSkipped) {
                        GL11C.glEnable(GL_DEPTH_TEST);
                        GL11C.glDepthFunc(GL_LESS);
                        depthMask.invoke(true);
                        shadowEntities(
                                s, mul4(rd, mv), s.camX + mX, s.camY + mY, s.camZ + mZ, nowC, yaw1);
                        GL30C.glBindVertexArray(vao);
                        GL20C.glUseProgram(progMesh);
                    }
                }
            }
            if (real) {
                if (beamNow) {
                    beamDraw(s, tMv1, s.tPj, s.tx + mX, s.ty + mY, s.tz + mZ, 2);
                } else {
                    bindUnit(0, s.atlasTex);
                    bindUnit(1, s.lightTex);
                    HitchTerrain.draw(
                            s.terrainSnap,
                            tMv1,
                            s.tPj,
                            s.tx + mX,
                            s.ty + mY,
                            s.tz + mZ,
                            true,
                            hitchSerial);
                }
                GL30C.glBindVertexArray(vao);
                if (s.rainValid && rainLayerOk(s, nowC)) {
                    GL11C.glEnable(GL_DEPTH_TEST);
                    GL11C.glDepthFunc(0x0203);
                    depthMask.invoke(false);
                    bindUnit(1, s.rainColor);
                    bindUnit(3, s.rainDepth);
                    GL20C.glUseProgram(progMesh);
                    GL20C.glUniform3f(uMDelta, (float) mX, (float) mY, (float) mZ);
                    GL20C.glUniform1i(uMEntCount, 0);
                    GL20C.glUniform1i(uMUseFlow, 0);
                    GL20C.glUniform1f(
                            uMRainFall,
                            (float) (Math.max(0.0, (nowC - s.tf) / 1.0e9) * (s.snow ? 1.0 : 8.0)));
                    GL20C.glUniform1f(uMPj11, s.pj[5]);
                    GL20C.glUniform1i(uMLayer, 4);
                    GL11C.glEnable(GL_BLEND);
                    GL11C.glBlendFunc(1, 0x0303);
                    final int stepR = Math.max(2, Math.round(s.h / 540.0F));
                    final int gwR = (s.vrect[2] - s.vrect[0] + stepR - 1) / stepR,
                            ghR = (s.vrect[3] - s.vrect[1] + stepR - 1) / stepR;
                    GL11C.glDrawArrays(GL_TRIANGLES, 0, gwR * ghR * 6);
                    GL11C.glDisable(GL_BLEND);
                    depthMask.invoke(true);
                    GL11C.glDepthFunc(GL_LESS);
                }
            }
            GL11C.glDisable(GL_DEPTH_TEST);
            GL11C.glDisable(GL_BLEND);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, raceTarget);
            GL11C.glViewport(0, 0, s.w, s.h);
            bandCut(0, s.w);
            bindUnit(0, s.tex);
            bindUnit(1, s.worldTex);
            bindUnit(2, warpTex);
            GL20C.glUseProgram(progLate);
            worldUniforms(s, true);
            if (s.handValid) {
                bindUnit(4, s.handTex);
            }
            handLayNow = li >= 0 && li < s.handLayN ? li : -1;
            if (handLayNow >= 0) {
                bindUnit(5, s.handLay[handLayNow]);
            }
            hudUniforms(s, drawDue != 0L);
            HitchTerrain.setHoles(null, 0);
            GL20C.glUniform1i(uLMode, ivp != null ? 2 : 1);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
        } else {
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, raceTarget);
            GL11C.glViewport(0, 0, s.w, s.h);
            bandCut(0, s.w);
            GL20C.glUniform1i(uLMode, 1);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
        }
        GL13C.glActiveTexture(GL_TEXTURE0);
        GL30C.glBindVertexArray(0);
        GL20C.glUseProgram(0);
        if (drawChecks < 3) {
            drawChecks++;
            check(late ? "late warp" : move ? "moved picture" : "turned picture");
        }
    }

    private static volatile int terrainTest;
    private static long nextTestAt;
    private static int testTries, progTest, uTSize, uTP, testFbo, testTex;
    private static final int TW = 64, TH = 36;
    private static java.nio.ByteBuffer testOut;

    private static final String FS_TEST =
            "#version 150\n"
                    + "uniform sampler2D realD; uniform sampler2D ourD; uniform sampler2D realC; uniform sampler2D ourC;\n"
                    + "uniform vec2 size; uniform vec2 P; uniform vec4 vrect;\n"
                    + "out vec4 color;\n"
                    + "float dist(float d) { return P.y / ((d * 2.0 - 1.0) + P.x); }\n"
                    + "void main() {\n"
                    + "  ivec2 p = ivec2(vrect.xy + (gl_FragCoord.xy - 0.5) / vec2("
                    + (TW - 1)
                    + ".0, "
                    + (TH - 1)
                    + ".0) * (vrect.zw - vrect.xy - 1.0));\n"
                    + "  float a = texelFetch(realD, p, 0).r, b = texelFetch(ourD, p, 0).r;\n"
                    + "  if (a >= 0.999999 || b >= 0.999999) { color = vec4(0.0); return; }\n"
                    + "  float da = dist(a), db = dist(b);\n"
                    + "  float rel = (db - da) / max(da, 1e-3);\n"
                    + "  float match = abs(rel) < 0.01 ? 1.0 : 0.0;\n"
                    + "  float front = rel < -0.02 ? 1.0 : 0.0;\n"
                    + "  vec3 cd = abs(texelFetch(realC, p, 0).rgb - texelFetch(ourC, p, 0).rgb);\n"
                    + "  float col = (match > 0.5 && max(cd.r, max(cd.g, cd.b)) < 0.1) ? 1.0 : 0.0;\n"
                    + "  color = vec4(1.0, match, front, col);\n"
                    + "}\n";

    private static void selfTest(Slot s) {
        try {
            if (progTest == 0) {
                progTest = program(VS, FS_TEST);
                GL20C.glUseProgram(progTest);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "realD"), 3);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "ourD"), 4);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "realC"), 1);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "ourC"), 2);
                uTSize = (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "size");
                uTP = (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "P");
                uTVrect = (int) GL20C.glGetUniformLocation(progTest, (CharSequence) "vrect");
                GL20C.glUseProgram(0);
                testTex = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(testTex, 1, GL_RGBA8, TW, TH);
                testFbo = fboOf(testTex, 0);
                testOut =
                        java.nio.ByteBuffer.allocateDirect(TW * TH * 4)
                                .order(java.nio.ByteOrder.nativeOrder());
            }
            ensureWarp(s.bw, s.bh);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, warpFbo);
            GL11C.glViewport(0, 0, s.bw, s.bh);
            depthMask.invoke(true);
            clear.invoke(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            bindUnit(0, s.atlasTex);
            bindUnit(1, s.lightTex);
            final boolean drew =
                    HitchTerrain.draw(
                            s.terrainSnap, s.tMv, s.tPj, s.tx, s.ty, s.tz, false, -2L - testTries);
            GL11C.glDisable(GL_DEPTH_TEST);
            GL11C.glDisable(GL_BLEND);
            if (!drew) {
                retryTest();
                return;
            }
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, testFbo);
            GL11C.glViewport(0, 0, TW, TH);
            GL20C.glUseProgram(progTest);
            GL20C.glUniform2f(uTSize, (float) s.bw, (float) s.bh);
            GL20C.glUniform2f(uTP, s.pj[10], s.pj[14]);
            uniform4f(uTVrect, s.vrect[0], s.vrect[1], s.vrect[2], s.vrect[3]);
            bindUnit(1, s.worldTex);
            bindUnit(2, warpTex);
            bindUnit(3, s.depthTex);
            bindUnit(4, warpDepth);
            GL13C.glActiveTexture(GL_TEXTURE0);
            GL30C.glBindVertexArray(vao);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
            GL11C.glReadPixels(0, 0, TW, TH, 6408, 5121, testOut);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
            int valid = 0, match = 0, front = 0, col = 0;
            for (int i = 0; i < TW * TH; i++) {
                if ((testOut.get(i * 4) & 0xFF) > 127) {
                    valid++;
                    match += (testOut.get(i * 4 + 1) & 0xFF) > 127 ? 1 : 0;
                    front += (testOut.get(i * 4 + 2) & 0xFF) > 127 ? 1 : 0;
                    col += (testOut.get(i * 4 + 3) & 0xFF) > 127 ? 1 : 0;
                }
            }
            final String result =
                    String.format(
                            "%d points with terrain, %.0f %% at the same depth, %.0f %% nearer than the game's,"
                                    + " %.0f %% of the matching ones the same colour",
                            valid,
                            100.0 * match / Math.max(1, valid),
                            100.0 * front / Math.max(1, valid),
                            100.0 * col / Math.max(1, match));
            if (valid < 200) {
                retryTest();
                return;
            }
            if (match >= valid * 0.5 && front <= valid * 0.08 && col >= match * 0.7) {
                terrainTest = 1;
            } else {
                testTries = Math.max(testTries, 20);
                nextTestAt = System.nanoTime() + 30_000_000_000L;
                Apex.LOG.warn(
                        "Hitchless real terrain: does not match the game ({}); tested again in 30 s, hitches use the moved"
                                + " picture meanwhile",
                        result);
            }
        } catch (Throwable t) {
            terrainTest = -1;
            Apex.LOG.warn(
                    "Hitchless real terrain: the self-test failed; off, hitches use the moved picture",
                    t);
            resetGl();
        }
    }

    private static void resetGl() {
        try {
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
            GL20C.glUseProgram(0);
            GL30C.glBindVertexArray(0);
        } catch (Throwable ignored) {
        }
    }

    private static int cmpFbo, cmpTex;
    private static int voxRuns;
    private static java.nio.ByteBuffer checkOut;
    private static final int CW = 128, CH = 72;
    private static int vInd,
            vBricks,
            vMats,
            vTG,
            vTF,
            vTW,
            vCol,
            vDep,
            vColFbo,
            vDepFbo,
            vW,
            vH,
            progBeam,
            progVCmp,
            vMatsUp;
    private static int uBIvp,
            uBVp,
            uBCam,
            uBSize,
            uBMode,
            uBFogC,
            uBFogP,
            uBTint,
            uBMaxT,
            uBPix,
            uBAo,
            uCPv,
            uCSizeV,
            uCVrect;
    private static java.nio.ByteBuffer vBuf, vMatBuf, vIndBuf, vTintBuf;
    private static boolean voxBroken;
    private static VoxelWorld.Index vIdx;
    private static int gpuBrickSeq;
    private static double vAvgDepth = -1, vAvgCol = -1;
    private static int vChecks;
    private static long nextVoxAt;
    private static volatile boolean beamOk;

    static final class BeamGpu {
        final int ind, bricks, mats, tG, tF, tW, ox, oz;
        final long fence;

        BeamGpu(int ind, int bricks, int mats, int tG, int tF, int tW, int ox, int oz, long fence) {
            this.ind = ind;
            this.bricks = bricks;
            this.mats = mats;
            this.tG = tG;
            this.tF = tF;
            this.tW = tW;
            this.ox = ox;
            this.oz = oz;
            this.fence = fence;
        }
    }

    static volatile BeamGpu beamGpu;
    private static BeamGpu beamPending;
    private static int vInd2, curInd;
    private static final java.util.ArrayDeque<Long> OLD_FENCES = new java.util.ArrayDeque<>();

    static String beamVs() {
        return VS;
    }

    static String beamFs() {
        return FS_BEAM;
    }

    static double[] toDp(float[] a) {
        return toD(a);
    }

    static float[] toFp(double[] a) {
        return toF(a);
    }

    static boolean beamGameUsable() {
        return !voxBroken && beamGpu != null && (beamOk);
    }

    private static final String FS_BEAM =
            "#version 150\n"
                    + "uniform usampler3D ind; uniform usampler3D bricks; uniform sampler2D mats; uniform sampler2D atlas; uniform sampler2D lmap;\n"
                    + "uniform sampler2D tG; uniform sampler2D tF; uniform sampler2D tW;\n"
                    + "uniform mat4 IVP; uniform mat4 VP; uniform vec3 camW; uniform vec2 size; uniform int mode;\n"
                    + "uniform vec4 fogC; uniform vec3 fogP; uniform vec2 tintOff; uniform float maxT; uniform float pixA; uniform int aoOn;\n"
                    + "out vec4 color;\n"
                    + "const int WB = "
                    + VoxelWorld.WB
                    + ";\n"
                    + "const uint AIR = 0xF00000u;\n"
                    + "vec4 matT(int m, int k) { return texelFetch(mats, ivec2(k, m), 0); }\n"
                    + "uint brick(uint e, ivec3 p) { int n = int(e) - 1;\n"
                    + "  return texelFetch(bricks, ivec3((n % "
                    + VoxelWorld.BX
                    + ") * 16, ((n / "
                    + VoxelWorld.BX
                    + ") % "
                    + VoxelWorld.BY
                    + ") * 16,"
                    + " (n / "
                    + (VoxelWorld.BX * VoxelWorld.BY)
                    + ") * 16) + (p & 15), 0).r; }\n"
                    + "uint cellAt(ivec3 p) {\n"
                    + "  if (p.x < 0 || p.y < 0 || p.z < 0 || p.x >= WB || p.y >= 256 || p.z >= WB) return AIR;\n"
                    + "  uint e = texelFetch(ind, p >> 4, 0).r; return e == 0u ? AIR : brick(e, p); }\n"
                    + "bool opq(uint c) { return (c & 0x1000000u) != 0u; }\n"
                    + "vec3 lm(float bl, float sl) { return texture(lmap, (vec2(bl, sl) + 0.5) / 16.0).rgb; }\n"
                    + "vec3 tintOf(int k, int m, ivec3 p) {\n"
                    + "  if (k == 0) return vec3(1.0); if (k == 4) return matT(m, 26).rgb;\n"
                    + "  ivec2 q = ivec2((p.x + int(tintOff.x)) % WB, (p.z + int(tintOff.y)) % WB);\n"
                    + "  return k == 1 ? texelFetch(tG, q, 0).rgb : (k == 2 ? texelFetch(tF, q, 0).rgb : texelFetch(tW, q, 0).rgb); }\n"
                    + "vec4 faceTex(int m, int f, vec2 ab, ivec3 p, float t, float cosI, out bool any) {\n"
                    + "  vec4 col = vec4(0.0); any = false; int tk = int(matT(m, 25).w + 0.5);\n"
                    + "  for (int l = 0; l < 2; l++) {\n"
                    + "    vec4 A = matT(m, (f * 2 + l) * 2), B = matT(m, (f * 2 + l) * 2 + 1); int fl = int(B.w + 0.5);\n"
                    + "    if ((fl & 1) == 0) continue;\n"
                    + "    vec2 uv = A.xy + A.zw * ab.x + B.xy * ab.y; float lod = 0.0;\n"
                    + "    if ((fl & 8) == 0) { float g = max(length(A.zw), length(B.xy)) * float(textureSize(atlas, 0).x);\n"
                    + "      lod = max(0.0, log2(max(g * t * pixA / max(cosI, 0.15), 1e-6))); }\n"
                    + "    vec4 tx = textureLod(atlas, uv, lod);\n"
                    + "    if ((fl & 2) != 0) tx.rgb *= tintOf(tk, m, p);\n"
                    + "    tx.rgb *= B.z;\n"
                    + "    if (!any) col = tx; else col.rgb = mix(col.rgb, tx.rgb, tx.a);\n"
                    + "    any = true; }\n"
                    + "  return col; }\n"
                    + "vec3 smoothLight(ivec3 cell, int f, vec2 ab) {\n"
                    + "  int ax = f <= 1 ? 1 : (f <= 3 ? 2 : 0); int sg = (f & 1) == 0 ? -1 : 1;\n"
                    + "  ivec3 n = ivec3(0); n[ax] = sg; ivec3 q = cell + n;\n"
                    + "  ivec3 ea = ivec3(0), eb = ivec3(0);\n"
                    + "  if (f >= 4) { ea.z = 1; eb.y = 1; } else if (f <= 1) { ea.x = 1; eb.z = 1; } else { ea.x = 1; eb.y = 1; }\n"
                    + "  uint cq = cellAt(q); vec2 lq = vec2(float((cq >> 16) & 15u), float((cq >> 20) & 15u));\n"
                    + "  vec3 sum = vec3(0.0);\n"
                    + "  for (int k = 0; k < 4; k++) {\n"
                    + "    int ia = k & 1, ib = k >> 1; ivec3 da = ea * (ia == 1 ? 1 : -1), db = eb * (ib == 1 ? 1 : -1);\n"
                    + "    uint c1 = cellAt(q + da), c2 = cellAt(q + db); bool o1 = opq(c1), o2 = opq(c2);\n"
                    + "    uint cc = (o1 && o2) ? c1 : cellAt(q + da + db); bool oc = (o1 && o2) ? true : opq(cc);\n"
                    + "    vec2 l1 = vec2(float((c1 >> 16) & 15u), float((c1 >> 20) & 15u)), l2 = vec2(float((c2 >> 16) & 15u), float((c2 >> 20) & 15u));\n"
                    + "    vec2 lc = vec2(float((cc >> 16) & 15u), float((cc >> 20) & 15u));\n"
                    + "    if (((c1 >> 16) & 0xFFu) == 0u) l1 = lq; if (((c2 >> 16) & 0xFFu) == 0u) l2 = lq; if (((cc >> 16) & 0xFFu) == 0u) lc = lq;\n"
                    + "    float ao = (1.0 + (o1 ? 0.2 : 1.0) + (o2 ? 0.2 : 1.0) + (oc ? 0.2 : 1.0)) * 0.25;\n"
                    + "    float w = (ia == 1 ? ab.x : 1.0 - ab.x) * (ib == 1 ? ab.y : 1.0 - ab.y);\n"
                    + "    sum += w * lm((lq.x + l1.x + l2.x + lc.x) * 0.25, (lq.y + l1.y + l2.y + lc.y) * 0.25) * ao; }\n"
                    + "  return sum; }\n"
                    + "int faceOf(int axis, ivec3 st) { return axis == 0 ? (st.x > 0 ? 4 : 5) : (axis == 1 ? (st.y > 0 ? 0 : 1) : (st.z > 0 ? 2 : 3)); }\n"
                    + "void miss() { if (mode == 1) { color = vec4(1.0, 0.0, 0.0, 1.0); gl_FragDepth = 1.0; } else discard; }\n"
                    + "void main() {\n"
                    + "  vec2 ndc = gl_FragCoord.xy / size * 2.0 - 1.0;\n"
                    + "  vec4 a = IVP * vec4(ndc, -1.0, 1.0), b = IVP * vec4(ndc, 1.0, 1.0);\n"
                    + "  vec3 dir = normalize(b.xyz / b.w - a.xyz / a.w);\n"
                    + "  dir = vec3(abs(dir.x) < 1e-7 ? 1e-7 : dir.x, abs(dir.y) < 1e-7 ? 1e-7 : dir.y, abs(dir.z) < 1e-7 ? 1e-7 : dir.z);\n"
                    + "  vec3 p0 = a.xyz / a.w; vec3 g = camW + p0, inv = 1.0 / dir;\n"
                    + "  vec3 t0 = -g * inv, t1 = (vec3(float(WB), 256.0, float(WB)) - g) * inv;\n"
                    + "  vec3 tmn = min(t0, t1), tmx = max(t0, t1);\n"
                    + "  float tin = max(max(tmn.x, tmn.y), max(tmn.z, 0.0)), tout = min(min(min(tmx.x, tmx.y), tmx.z), maxT);\n"
                    + "  if (tin >= tout) { miss(); return; }\n"
                    + "  ivec3 cell = clamp(ivec3(floor(g + dir * (tin + 1e-4))), ivec3(0), ivec3(WB - 1, 255, WB - 1));\n"
                    + "  ivec3 st = ivec3(dir.x > 0.0 ? 1 : -1, dir.y > 0.0 ? 1 : -1, dir.z > 0.0 ? 1 : -1);\n"
                    + "  vec3 dt = abs(inv);\n"
                    + "  vec3 nx = (vec3(cell) + max(vec3(st), vec3(0.0)) - g) * inv;\n"
                    + "  int axis = -1; float tEnter = tin;\n"
                    + "  if (tin > 0.0) axis = (tmn.x >= tmn.y && tmn.x >= tmn.z) ? 0 : (tmn.y >= tmn.z ? 1 : 2);\n"
                    + "  uint prev = axis < 0 ? cellAt(cell) : AIR; uint prevMat = axis < 0 ? (prev & 0xFFFFu) : 0u; int prevMf = 0;\n"
                    + "  if (prevMat != 0u) prevMf = int(matT(int(prevMat), 26).w + 0.5);\n"
                    + "  for (int i = 0; i < 1600; i++) {\n"
                    + "    if (tEnter > tout) break;\n"
                    + "    uint e = texelFetch(ind, cell >> 4, 0).r;\n"
                    + "    if (e == 0u) {\n"
                    + "      vec3 slo = vec3((cell >> 4) * 16), shi = slo + 16.0;\n"
                    + "      vec3 tF = max((slo - g) * inv, (shi - g) * inv);\n"
                    + "      float te = min(tF.x, min(tF.y, tF.z));\n"
                    + "      int ax = (tF.x <= tF.y && tF.x <= tF.z) ? 0 : (tF.y <= tF.z ? 1 : 2);\n"
                    + "      ivec3 nc = clamp(ivec3(floor(g + dir * te)), ivec3(slo), ivec3(shi) - 1);\n"
                    + "      nc[ax] = st[ax] > 0 ? int(shi[ax]) : int(slo[ax]) - 1;\n"
                    + "      cell = nc; tEnter = te; axis = ax; prev = AIR; prevMat = 0u; prevMf = 0;\n"
                    + "      if (cell.x < 0 || cell.y < 0 || cell.z < 0 || cell.x >= WB || cell.y >= 256 || cell.z >= WB) break;\n"
                    + "      nx = (vec3(cell) + max(vec3(st), vec3(0.0)) - g) * inv;\n"
                    + "      continue;\n"
                    + "    }\n"
                    + "    uint c = brick(e, cell); uint m = c & 0xFFFFu;\n"
                    + "    float tExit = min(nx.x, min(nx.y, nx.z));\n"
                    + "    int mf = 0;\n"
                    + "    if (m != 0u) {\n"
                    + "      int mi = int(m); vec4 X0 = matT(mi, 24), X1 = matT(mi, 25); mf = int(matT(mi, 26).w + 0.5);\n"
                    + "      int kind = int(X0.w + 0.5); bool transl = (mf & 1) != 0;\n"
                    + "      bool cull = (m == prevMat && (mf & 2) != 0) || ((mf & 4) != 0 && (prevMf & 4) != 0 && (mf & 1) == (prevMf & 1));\n"
                    + "      if ((mode == 2 || !transl) && !cull) {\n"
                    + "        float th = -1.0; int f = 0; bool boundary = false;\n"
                    + "        if (kind == 0) { if (axis >= 0) { th = tEnter; f = faceOf(axis, st); boundary = true; } }\n"
                    + "        else if (kind == 1 || kind == 3) {\n"
                    + "          vec3 u0 = (vec3(cell) + X0.xyz - g) * inv, u1 = (vec3(cell) + X1.xyz - g) * inv;\n"
                    + "          vec3 umn = min(u0, u1), umx = max(u0, u1);\n"
                    + "          float a0 = max(max(umn.x, umn.y), umn.z), a1 = min(min(umx.x, umx.y), umx.z);\n"
                    + "          if (a0 <= a1 && a0 >= tEnter - 1e-4 && a0 <= tExit + 1e-4) {\n"
                    + "            th = a0; int ax2 = (umn.x >= umn.y && umn.x >= umn.z) ? 0 : (umn.y >= umn.z ? 1 : 2);\n"
                    + "            f = faceOf(ax2, st); float pl = st[ax2] > 0 ? X0[ax2] : X1[ax2];\n"
                    + "            boundary = pl < 1e-3 || pl > 0.999; }\n"
                    + "        } else if (kind == 2) {\n"
                    + "          vec3 o = g - vec3(cell); float best = 1e9; int bf = -1;\n"
                    + "          for (int k = 0; k < 2; k++) {\n"
                    + "            float num = k == 0 ? -(o.x - o.z) : 1.0 - (o.x + o.z), den = k == 0 ? dir.x - dir.z : dir.x + dir.z;\n"
                    + "            if (abs(den) < 1e-6) continue;\n"
                    + "            float tt = num / den;\n"
                    + "            if (tt < tEnter - 1e-4 || tt > tExit + 1e-4 || tt >= best) continue;\n"
                    + "            vec3 lp = o + dir * tt;\n"
                    + "            if (lp.y < 0.0 || lp.y > 1.0 || lp.x < 0.0 || lp.x > 1.0) continue;\n"
                    + "            bool an; vec4 tc = faceTex(mi, k, lp.xy, cell, tt, 0.7, an);\n"
                    + "            if (an && tc.a >= 0.1) { best = tt; bf = k; } }\n"
                    + "          if (bf >= 0) { th = best; f = bf; }\n"
                    + "        }\n"
                    + "        if (th >= 0.0) {\n"
                    + "          vec3 lc = clamp(g + dir * th - vec3(cell), 0.0, 1.0);\n"
                    + "          vec2 ab = kind == 2 ? lc.xy : (f >= 4 ? vec2(lc.z, lc.y) : (f <= 1 ? vec2(lc.x, lc.z) : vec2(lc.x, lc.y)));\n"
                    + "          int fa = f <= 1 ? 1 : (f <= 3 ? 2 : 0);\n"
                    + "          float cosI = kind == 2 ? 0.7 : abs(dir[fa]);\n"
                    + "          bool an; vec4 col = faceTex(mi, f, ab, cell, th, cosI, an);\n"
                    + "          if (an && (col.a >= 0.1 || transl)) {\n"
                    + "            if (mode == 2 && !transl) { discard; }\n"
                    + "            uint lb = (boundary && kind != 2) ? ((prev >> 16) & 0xFFu) : ((c >> 16) & 0xFFu);\n"
                    + "            vec3 light = (aoOn != 0 && kind == 0 && boundary) ? smoothLight(cell, f, ab) : lm(float(lb & 15u), float(lb >> 4));\n"
                    + "            col.rgb *= light;\n"
                    + "            vec3 rel = p0 + dir * th;\n"
                    + "            if (fogP.x > 0.5) { float k = clamp((fogP.z - length(rel)) / max(fogP.z - fogP.y, 1e-3), 0.0, 1.0); col.rgb = mix(fogC.rgb, col.rgb, k); }\n"
                    + "            vec4 clip = VP * vec4(rel, 1.0); float d = clip.z / clip.w * 0.5 + 0.5;\n"
                    + "            gl_FragDepth = d;\n"
                    + "            color = mode == 1 ? vec4(d, 0.0, 0.0, 1.0) : (mode == 2 ? col : vec4(col.rgb, 1.0));\n"
                    + "            return;\n"
                    + "          }\n"
                    + "        }\n"
                    + "      }\n"
                    + "    }\n"
                    + "    prev = c; prevMat = m; prevMf = mf;\n"
                    + "    if (nx.x < nx.y && nx.x < nx.z) { tEnter = nx.x; cell.x += st.x; nx.x += dt.x; axis = 0; }\n"
                    + "    else if (nx.y < nx.z) { tEnter = nx.y; cell.y += st.y; nx.y += dt.y; axis = 1; }\n"
                    + "    else { tEnter = nx.z; cell.z += st.z; nx.z += dt.z; axis = 2; }\n"
                    + "    if (cell.x < 0 || cell.y < 0 || cell.z < 0 || cell.x >= WB || cell.y >= 256 || cell.z >= WB) break;\n"
                    + "  }\n"
                    + "  miss();\n"
                    + "}\n";

    private static final String FS_VCMP =
            "#version 150\n"
                    + "uniform sampler2D realD; uniform sampler2D voxD; uniform sampler2D realC; uniform sampler2D voxC;\n"
                    + "uniform vec2 size; uniform vec2 P; uniform vec4 vrect; out vec4 color;\n"
                    + "float dist(float d) { return P.y / ((d * 2.0 - 1.0) + P.x); }\n"
                    + "void main() {\n"
                    + "  ivec2 p = ivec2(vrect.xy + (gl_FragCoord.xy - 0.5) / vec2("
                    + (CW - 1)
                    + ".0, "
                    + (CH - 1)
                    + ".0) * (vrect.zw - vrect.xy - 1.0));\n"
                    + "  float a = texelFetch(realD, p, 0).r, b = texelFetch(voxD, p, 0).r;\n"
                    + "  if (b >= 0.999999) { color = vec4(0.0); return; }\n"
                    + "  float da = a >= 0.999999 ? 1e9 : dist(a), db = dist(b);\n"
                    + "  float rel = (db - da) / max(da, 1e-3);\n"
                    + "  float same = abs(rel) < 0.01 ? 1.0 : 0.0;\n"
                    + "  float gameNearer = rel > 0.02 ? 1.0 : 0.0;\n"
                    + "  vec3 cd = abs(texelFetch(realC, p, 0).rgb - texelFetch(voxC, p, 0).rgb);\n"
                    + "  float col = (same > 0.5 && max(cd.r, max(cd.g, cd.b)) < 0.06) ? 1.0 : 0.0;\n"
                    + "  color = vec4(1.0, same, gameNearer, col);\n"
                    + "}\n";

    private static int uloc(int prog, String name) throws Throwable {
        return (int) GL20C.glGetUniformLocation(prog, (CharSequence) name);
    }

    private static boolean beamInit() throws Throwable {
        if (progBeam != 0) {
            return true;
        }
        progBeam = program(VS, FS_BEAM);
        GL20C.glUseProgram(progBeam);
        final String[] samplers = {"ind", "bricks", "mats", "atlas", "lmap", "tG", "tF", "tW"};
        for (int i = 0; i < samplers.length; i++) {
            GL20C.glUniform1i(uloc(progBeam, samplers[i]), i);
        }
        uBIvp = uloc(progBeam, "IVP");
        uBVp = uloc(progBeam, "VP");
        uBCam = uloc(progBeam, "camW");
        uBSize = uloc(progBeam, "size");
        uBMode = uloc(progBeam, "mode");
        uBFogC = uloc(progBeam, "fogC");
        uBFogP = uloc(progBeam, "fogP");
        uBTint = uloc(progBeam, "tintOff");
        uBMaxT = uloc(progBeam, "maxT");
        uBPix = uloc(progBeam, "pixA");
        uBAo = uloc(progBeam, "aoOn");
        progVCmp = program(VS, FS_VCMP);
        GL20C.glUseProgram(progVCmp);
        GL20C.glUniform1i(uloc(progVCmp, "realD"), 3);
        GL20C.glUniform1i(uloc(progVCmp, "voxD"), 4);
        GL20C.glUniform1i(uloc(progVCmp, "realC"), 1);
        GL20C.glUniform1i(uloc(progVCmp, "voxC"), 2);
        uCSizeV = uloc(progVCmp, "size");
        uCPv = uloc(progVCmp, "P");
        uCVrect = uloc(progVCmp, "vrect");
        GL20C.glUseProgram(0);
        final int W = VoxelWorld.W, H = VoxelWorld.H;
        vInd = (int) GL45C.glCreateTextures(0x806F);
        GL45C.glTextureStorage3D(vInd, 1, 0x8236, W, H, W);
        vInd2 = (int) GL45C.glCreateTextures(0x806F);
        GL45C.glTextureStorage3D(vInd2, 1, 0x8236, W, H, W);
        curInd = vInd;
        vBricks = (int) GL45C.glCreateTextures(0x806F);
        GL45C.glTextureStorage3D(
                vBricks, 1, 0x8236, VoxelWorld.BX * 16, VoxelWorld.BY * 16, VoxelWorld.BZ * 16);
        vMats = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(vMats, 1, 0x8814, VoxelWorld.MAT_TEXELS, VoxelWorld.MAT_MAX);
        vTG = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(vTG, 1, GL_RGBA8, VoxelWorld.WB, VoxelWorld.WB);
        vTF = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(vTF, 1, GL_RGBA8, VoxelWorld.WB, VoxelWorld.WB);
        vTW = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(vTW, 1, GL_RGBA8, VoxelWorld.WB, VoxelWorld.WB);
        for (int t : new int[] {vInd, vInd2, vBricks, vMats, vTG, vTF, vTW}) {
            GL45C.glTextureParameteri(t, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            GL45C.glTextureParameteri(t, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        }
        vBuf = java.nio.ByteBuffer.allocateDirect(4096 * 4).order(java.nio.ByteOrder.nativeOrder());
        vTintBuf =
                java.nio.ByteBuffer.allocateDirect(256 * 4).order(java.nio.ByteOrder.nativeOrder());
        vIndBuf =
                java.nio.ByteBuffer.allocateDirect(W * H * W * 4)
                        .order(java.nio.ByteOrder.nativeOrder());
        vMatBuf =
                java.nio.ByteBuffer.allocateDirect(VoxelWorld.MAT_MAX * VoxelWorld.MAT_TEXELS * 16)
                        .order(java.nio.ByteOrder.nativeOrder());
        cmpTex = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(cmpTex, 1, GL_RGBA8, CW, CH);
        cmpFbo = fboOf(cmpTex, 0);
        checkOut =
                java.nio.ByteBuffer.allocateDirect(CW * CH * 4)
                        .order(java.nio.ByteOrder.nativeOrder());
        return true;
    }

    private static void beamSync() {
        if (voxBroken) {
            return;
        }
        try {
            VoxelWorld.lastSync = System.nanoTime();
            if (!beamInit()) {
                return;
            }
            if (beamPending != null) {
                final int st = (int) GL32C.glClientWaitSync(beamPending.fence, 0, 0L);
                if (st != 0x911A && st != 0x911C) {
                    return;
                }
                beamGpu = beamPending;
                beamPending = null;
            }
            boolean up = false;
            for (int n = 0; n < 64; n++) {
                final VoxelWorld.Brick b = VoxelWorld.BRICKS.poll();
                if (b == null) {
                    break;
                }
                up = true;
                vBuf.clear();
                vBuf.asIntBuffer().put(b.cells);
                vBuf.limit(4096 * 4);
                final int bx = b.slot % VoxelWorld.BX,
                        by = b.slot / VoxelWorld.BX % VoxelWorld.BY,
                        bz = b.slot / (VoxelWorld.BX * VoxelWorld.BY);
                GL45C.glTextureSubImage3D(
                        vBricks, 0, bx * 16, by * 16, bz * 16, 16, 16, 16, 0x8D94, 0x1405, vBuf);
                gpuBrickSeq = b.seq;
            }
            for (int n = 0; n < 64; n++) {
                final VoxelWorld.Tint t = VoxelWorld.TINTS.poll();
                if (t == null) {
                    break;
                }
                up = true;
                final int xo = Math.floorMod(t.x0, VoxelWorld.WB),
                        zo = Math.floorMod(t.z0, VoxelWorld.WB);
                final int[][] all = {t.grass, t.foliage, t.water};
                final int[] tex = {vTG, vTF, vTW};
                for (int k = 0; k < 3; k++) {
                    vTintBuf.clear();
                    vTintBuf.asIntBuffer().put(all[k]);
                    vTintBuf.limit(256 * 4);
                    GL45C.glTextureSubImage2D(tex[k], 0, xo, zo, 16, 16, 0x1908, 0x1401, vTintBuf);
                }
            }
            final int mc = VoxelWorld.matCount;
            if (mc != vMatsUp) {
                vMatBuf.clear();
                vMatBuf.asFloatBuffer().put(VoxelWorld.mats, 0, mc * VoxelWorld.MAT_TEXELS * 4);
                vMatBuf.limit(mc * VoxelWorld.MAT_TEXELS * 16);
                GL45C.glTextureSubImage2D(
                        vMats, 0, 0, 0, VoxelWorld.MAT_TEXELS, mc, 0x1908, 0x1406, vMatBuf);
                vMatsUp = mc;
                up = true;
            }
            final VoxelWorld.Index idx = VoxelWorld.index;
            if (idx == null) {
                vIdx = null;
                beamGpu = null;
                beamPending = null;
            } else if (idx != vIdx && idx.seq <= gpuBrickSeq) {
                vIndBuf.clear();
                vIndBuf.asIntBuffer().put(idx.ind);
                vIndBuf.limit(idx.ind.length * 4);
                final int next = curInd == vInd ? vInd2 : vInd;
                GL45C.glTextureSubImage3D(
                        next,
                        0,
                        0,
                        0,
                        0,
                        VoxelWorld.W,
                        VoxelWorld.H,
                        VoxelWorld.W,
                        0x8D94,
                        0x1405,
                        vIndBuf);
                curInd = next;
                vIdx = idx;
                VoxelWorld.gpuIndexVersion = idx.version;
                up = true;
            }
            if (up && vIdx != null) {
                final long fence = (long) GL32C.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                GL11C.glFlush();
                final BeamGpu g =
                        new BeamGpu(
                                curInd,
                                vBricks,
                                vMats,
                                vTG,
                                vTF,
                                vTW,
                                VoxelWorld.originX(vIdx),
                                VoxelWorld.originZ(vIdx),
                                fence);
                beamPending = g;
                OLD_FENCES.add(fence);
                while (OLD_FENCES.size() > 16) {
                    GL32C.glDeleteSync((long) OLD_FENCES.poll());
                }
            }
        } catch (Throwable t) {
            voxBroken = true;
            Apex.LOG.warn("Beam off after an error", t);
        }
    }

    private static boolean beamUse() {
        return !voxBroken && progBeam != 0 && vIdx != null && (beamOk);
    }

    private static boolean beamPass(
            Slot s, float[] mv, float[] pj, double cx, double cy, double cz, int mode, int w, int h)
            throws Throwable {
        final VoxelWorld.Index idx = vIdx;
        if (idx == null) {
            return false;
        }
        final double[] vp = mul4(toD(pj), toD(mv));
        final double[] ivp = inv4(vp);
        if (ivp == null) {
            return false;
        }
        final int ox = VoxelWorld.originX(idx), oz = VoxelWorld.originZ(idx);
        final net.minecraft.client.options.GameOptions o =
                net.minecraft.client.Minecraft.getInstance().options;
        GL20C.glUseProgram(progBeam);
        GL20C.glUniformMatrix4fv(uBIvp, false, toF(ivp));
        GL20C.glUniformMatrix4fv(uBVp, false, toF(vp));
        GL20C.glUniform3f(uBCam, (float) (cx - ox), (float) cy, (float) (cz - oz));
        GL20C.glUniform2f(uBSize, (float) w, (float) h);
        GL20C.glUniform1i(uBMode, mode);
        uniform4f(uBFogC, s.fog.r, s.fog.g, s.fog.b, 1.0F);
        GL20C.glUniform3f(
                uBFogP, s.fog.on && s.fog.mode == 9729 ? 1.0F : 0.0F, s.fog.start, s.fog.end);
        GL20C.glUniform2f(
                uBTint,
                (float) Math.floorMod(ox, VoxelWorld.WB),
                (float) Math.floorMod(oz, VoxelWorld.WB));
        GL20C.glUniform1f(uBMaxT, (float) (Math.max(2, o.viewDistance) * 16 + 8));
        GL20C.glUniform1f(uBPix, (float) (2.0 / (Math.abs(pj[5]) * h)));
        GL20C.glUniform1i(uBAo, o.ambientOcclusion > 0 ? 1 : 0);
        GL13C.glActiveTexture(GL_TEXTURE0);
        GL11C.glBindTexture(0x806F, curInd);
        GL13C.glActiveTexture(GL_TEXTURE0 + 1);
        GL11C.glBindTexture(0x806F, vBricks);
        bindUnit(2, vMats);
        bindUnit(3, s.atlasTex);
        bindUnit(4, s.lightTex);
        bindUnit(5, vTG);
        bindUnit(6, vTF);
        bindUnit(7, vTW);
        GL30C.glBindVertexArray(vao);
        GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
        GL13C.glActiveTexture(GL_TEXTURE0);
        GL11C.glBindTexture(0x806F, 0);
        GL13C.glActiveTexture(GL_TEXTURE0 + 1);
        GL11C.glBindTexture(0x806F, 0);
        GL13C.glActiveTexture(GL_TEXTURE0);
        return true;
    }

    private static boolean beamDraw(
            Slot s, float[] mv, float[] pj, double cx, double cy, double cz, int mode)
            throws Throwable {
        GL11C.glDisable(GL_CULL_FACE);
        GL11C.glEnable(GL_DEPTH_TEST);
        if (mode == 2) {
            GL11C.glDepthFunc(0x0203);
            depthMask.invoke(false);
            GL11C.glEnable(GL_BLEND);
            GL11C.glBlendFunc(0x0302, 0x0303);
        } else {
            GL11C.glDepthFunc(GL_LESS);
            depthMask.invoke(true);
            GL11C.glDisable(GL_BLEND);
        }
        final boolean ok = beamPass(s, mv, pj, cx, cy, cz, mode, s.bw, s.bh);
        GL11C.glDisable(GL_BLEND);
        depthMask.invoke(true);
        GL11C.glDepthFunc(GL_LESS);
        return ok;
    }

    private static void voxelCheck(Slot s) {
        if (voxBroken || !s.terrainValid || !s.depthValid || !s.mats || s.gui || vIdx == null) {
            return;
        }
        try {
            if (vColFbo == 0 || vW != s.bw || vH != s.bh) {
                vCol = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(vCol, 1, GL_RGBA8, s.bw, s.bh);
                vDep = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(vDep, 1, 0x822E, s.bw, s.bh);
                for (int t : new int[] {vCol, vDep}) {
                    GL45C.glTextureParameteri(t, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                    GL45C.glTextureParameteri(t, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                }
                vColFbo = fboOf(vCol, 0);
                vDepFbo = fboOf(vDep, 0);
                vW = s.bw;
                vH = s.bh;
            }
            GL11C.glDisable(GL_DEPTH_TEST);
            GL11C.glDisable(GL_BLEND);
            GL11C.glDisable(GL_CULL_FACE);
            for (int pass = 0; pass < 2; pass++) {
                GL30C.glBindFramebuffer(GL_FRAMEBUFFER, pass == 0 ? vColFbo : vDepFbo);
                GL11C.glViewport(0, 0, s.bw, s.bh);
                final float[] clr = {pass == 0 ? 0.0F : 1.0F, 0.0F, 0.0F, 0.0F};
                if (clearBufferfv == null) {
                    clearBufferfv =
                            h(
                                    "GL30C",
                                    "glClearBufferfv",
                                    void.class,
                                    int.class,
                                    int.class,
                                    float[].class);
                }
                clearBufferfv.invoke(0x1800, 0, clr);
                if (!beamPass(s, s.tMv, s.tPj, s.tx, s.ty, s.tz, pass, s.bw, s.bh)) {
                    GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
                    return;
                }
                if (pass == 0) {
                    GL11C.glEnable(GL_BLEND);
                    GL11C.glBlendFunc(0x0302, 0x0303);
                    beamPass(s, s.tMv, s.tPj, s.tx, s.ty, s.tz, 2, s.bw, s.bh);
                    GL11C.glDisable(GL_BLEND);
                }
            }
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, cmpFbo);
            GL11C.glViewport(0, 0, CW, CH);
            GL20C.glUseProgram(progVCmp);
            GL20C.glUniform2f(uCSizeV, (float) s.bw, (float) s.bh);
            GL20C.glUniform2f(uCPv, s.pj[10], s.pj[14]);
            uniform4f(uCVrect, s.vrect[0], s.vrect[1], s.vrect[2], s.vrect[3]);
            bindUnit(1, s.worldTex);
            bindUnit(2, vCol);
            bindUnit(3, s.depthTex);
            bindUnit(4, vDep);
            GL13C.glActiveTexture(GL_TEXTURE0);
            GL30C.glBindVertexArray(vao);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
            checkOut.clear();
            GL11C.glReadPixels(0, 0, CW, CH, 6408, 5121, checkOut);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
            int hit = 0, same = 0, near = 0, col = 0;
            for (int i = 0; i < CW * CH; i++) {
                if ((checkOut.get(i * 4) & 0xFF) > 127) {
                    hit++;
                    same += (checkOut.get(i * 4 + 1) & 0xFF) > 127 ? 1 : 0;
                    near += (checkOut.get(i * 4 + 2) & 0xFF) > 127 ? 1 : 0;
                    col += (checkOut.get(i * 4 + 3) & 0xFF) > 127 ? 1 : 0;
                }
            }
            final double cover = 100.0 * hit / (CW * CH),
                    pSame = 100.0 * same / Math.max(1, hit),
                    pNear = 100.0 * near / Math.max(1, hit);
            final double pCol = 100.0 * col / Math.max(1, same);
            if (cover < 5.0) {
                return;
            }
            final double k = vAvgDepth < 0 ? 1.0 : 0.2;
            vAvgDepth = vAvgDepth < 0 ? pSame : vAvgDepth + (pSame - vAvgDepth) * k;
            vAvgCol = vAvgCol < 0 ? pCol : vAvgCol + (pCol - vAvgCol) * k;
            vChecks++;
            final boolean was = beamOk;
            beamOk =
                    was
                            ? vAvgDepth >= 94.0 && vAvgCol >= 86.0
                            : vChecks >= 3
                                    && vAvgDepth >= 96.0
                                    && vAvgCol >= 90.0
                                    && VoxelWorld.dirtyLeft < 256;
        } catch (Throwable t) {
            voxBroken = true;
            Apex.LOG.warn("Beam check off after an error", t);
            resetGl();
        }
    }

    static volatile int raceTarget;
    private static int raceFbo, raceTex, raceW, raceH;
    private static boolean raceFront;
    private static long raceLeadNs = -1L, raceStart, raceTestAt;
    private static int raceTries;
    private static MethodHandle namedDrawBuffer, scissorH;
    private static final double RACE_ACTIVE = 0.96;
    private static final int RACE_MAX_BANDS = 256;
    private static double drawYaw, drawPitch;

    private static boolean raceUsable(Slot s) {
        if (s == null
                || !Native.LINUX
                || BeamRace.front != 1 && ScanOut.state != 1 && !swapOk()
                || raceOff) {
            return false;
        }
        return Vblank.ready()
                && Vblank.period() > 0.0
                && s.worldValid
                && s.turnable
                && !s.gui
                && grabbed
                && RawMouse.ok()
                && firstPerson();
    }

    private static void raceLeave() throws Throwable {
        ScanOut.leave();
        chaseHave = false;
        if (raceFront) {
            namedDrawBuffer.invoke(0, 0x0405);
            raceFront = false;
        }
    }

    private static void waitUntil(long t) {
        while (!stop) {
            final long r = t - System.nanoTime();
            if (r <= 0L) {
                return;
            }
            if (r > 300_000L) {
                LockSupport.parkNanos(r - 200_000L);
            } else {
                Thread.onSpinWait();
            }
        }
    }

    private static final int OUT_FRONT = 0, OUT_SWAP = 1, OUT_SCAN = 2, OUT_CHASE = 3;
    private static int c2Phase, c2Pick = OUT_FRONT;
    private static long c2Until;
    private static final long[] c2N = new long[2], c2Ns = new long[2];
    private static int bandY0 = -1, bandY1;
    private static int vkFbo, vkTex, vkW, vkH, vkPhase;
    private static boolean vkUse;
    private static long vkUntil;
    private static final long[] vkNs = new long[2], vkN = new long[2];

    private static boolean vkWanted() {
        if (!ScanOut.presentReady) {
            return false;
        }
        final long now = System.nanoTime();
        if (vkPhase == 0) {
            vkPhase = 1;
            vkUntil = now + 3_000_000_000L;
        } else if (vkPhase == 1 && now >= vkUntil) {
            vkPhase = 2;
            vkUntil = now + 3_000_000_000L;
        } else if (vkPhase == 2 && now >= vkUntil) {
            final double z = vkNs[0] / 1.0e6 / Math.max(1L, vkN[0]),
                    v = vkNs[1] / 1.0e6 / Math.max(1L, vkN[1]);
            vkUse = vkN[1] > 30 && v < z * 0.9;
            vkPhase = 3;
            if (!vkUse) {
                ScanOut.hidePresent();
            }
        }
        return vkPhase == 2 || vkPhase == 3 && vkUse;
    }

    private static long presentNs = -1L;

    private static long presentSpacing() {
        if (Vblank.ready() && Vblank.period() > 0.0) {
            return (long) (Vblank.period() * 0.95);
        }
        if (presentNs < 0L) {
            final double hz = desktopHz();
            presentNs = (long) (1.0e9 / (hz >= 24.0 && hz <= 1000.0 ? hz : 60.0) * 0.95);
        }
        return presentNs;
    }

    private static void swapOut() throws Throwable {
        final long t0 = System.nanoTime();
        final boolean vk = vkWanted();
        boolean done = false;
        if (vk) {
            if (vkFbo == 0 || vkW != ringW || vkH != ringH) {
                vkTex = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(vkTex, 1, GL_RGBA8, ringW, ringH);
                vkFbo = fboOf(vkTex, 0);
                vkW = ringW;
                vkH = ringH;
            }
            blit.invoke(
                    0,
                    vkFbo,
                    0,
                    0,
                    ringW,
                    ringH,
                    0,
                    0,
                    ringW,
                    ringH,
                    GL_COLOR_BUFFER_BIT,
                    GL_NEAREST);
            done = ScanOut.present(vkTex, ringW, ringH);
        }
        if (!done && !(vk && ScanOut.presentReady)) {
            ScanOut.hidePresent();
            surface.swapBuffers();
        }
        final int k = vk ? 1 : 0;
        if (vkPhase == 1 && k == 0 || vkPhase == 2 && k == 1) {
            vkNs[k] += System.nanoTime() - t0;
            vkN[k]++;
        }
    }

    private static boolean raceOff;
    private static long evalRefreshes, evalBands;

    private static boolean swapOk() {
        return !dev.apex.Overdrive.mailbox;
    }

    private static void bandCut(int shift, int width) throws Throwable {
        if (bandY0 < 0) {
            return;
        }
        if (scissorH == null) {
            scissorH =
                    h("GL11C", "glScissor", void.class, int.class, int.class, int.class, int.class);
        }
        GL11C.glEnable(GL_SCISSOR_TEST);
        scissorH.invoke(0, bandY0 + shift - 1, width, bandY1 - bandY0 + 2);
    }

    private static int pickOut(Slot s) {
        if (ScanOut.state == 1) {
            if (ScanOut.calibrationDue()) {
                ScanOut.calibrate();
            }
            if (ScanOut.begin(s.tex, s.w, s.h)) {
                return ScanOut.chaseReady() ? OUT_CHASE : OUT_SCAN;
            }
        }
        final boolean front = BeamRace.front == 1, swap = swapOk();
        if (front && swap) {
            final long now = System.nanoTime();
            if (c2Phase == 0) {
                c2Phase = 1;
                c2Until = now + 2_000_000_000L;
            } else if (c2Phase == 1 && now >= c2Until) {
                c2Phase = 2;
                c2Until = now + 2_000_000_000L;
            } else if (c2Phase == 2 && now >= c2Until) {
                final double f = c2Ns[0] / 1.0e6 / Math.max(1L, c2N[0]),
                        w = c2Ns[1] / 1.0e6 / Math.max(1L, c2N[1]);
                c2Pick = c2N[1] > 0 && (c2N[0] == 0 || w < f) ? OUT_SWAP : OUT_FRONT;
                c2Phase = 3;
            }
            return c2Phase == 1 ? OUT_FRONT : c2Phase == 2 ? OUT_SWAP : c2Pick;
        }
        return front ? OUT_FRONT : swap ? OUT_SWAP : -1;
    }

    private static boolean race(Slot s, boolean real) throws Throwable {
        if (namedDrawBuffer == null) {
            namedDrawBuffer =
                    h("GL45C", "glNamedFramebufferDrawBuffer", void.class, int.class, int.class);
        }
        if (raceFbo == 0 || raceW != s.w || raceH != s.h) {
            raceTex = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
            GL45C.glTextureStorage2D(raceTex, 1, GL_RGBA8, s.w, s.h);
            raceFbo = fboOf(raceTex, 0);
            raceW = s.w;
            raceH = s.h;
        }
        final int out = pickOut(s);
        if (out < 0) {
            return false;
        }
        if (out == OUT_FRONT) {
            if (!raceFront) {
                namedDrawBuffer.invoke(0, 0x0404);
                raceFront = true;
            }
        } else if (raceFront) {
            namedDrawBuffer.invoke(0, 0x0405);
            raceFront = false;
        }
        if (out != OUT_SCAN && out != OUT_CHASE) {
            ScanOut.leave();
        }
        final double period = Vblank.period();
        final long v0 = Vblank.lastVblank();
        final int hgt = s.h;
        final double lineNs = period * RACE_ACTIVE / hgt;
        final long lead = raceLeadNs < 0L ? 2_000_000L : raceLeadNs;
        final long now = System.nanoTime();
        final long n = (long) Math.ceil((now + lead - v0) / period);
        final long t0 = v0 + (long) (n * period);
        raceStart = t0;
        if (real) {
            s.shownAt = t0;
        }
        int how = out;
        if (out == OUT_CHASE) {
            try {
                if (chaseRefresh(s, t0, period, lineNs)) {
                    return true;
                }
                how = OUT_SCAN;
            } catch (Throwable t) {
                ScanOut.fail(t);
                drawDue = 0L;
                raceTarget = 0;
                how = swapOk() ? OUT_SWAP : OUT_FRONT;
                if (how == OUT_FRONT && !raceFront) {
                    namedDrawBuffer.invoke(0, 0x0404);
                    raceFront = true;
                }
            }
        }
        bandsRefresh(s, how, t0, period, lineNs, hgt);
        return true;
    }

    private static void bandsRefresh(
            Slot s, int out, long t0, double period, double lineNs, int hgt) throws Throwable {
        final long lead = raceLeadNs < 0L ? 2_000_000L : raceLeadNs;
        final int bands =
                (int) Math.max(1L, Math.min(RACE_MAX_BANDS, (long) (period * 0.8 / lead)));
        long worst = 0L, free = System.nanoTime();
        for (int b = 0; b < bands && !stop; b++) {
            final int y0 = b * hgt / bands, y1 = (b + 1) * hgt / bands;
            final long scan = t0 + (long) (y0 * lineNs);
            waitUntil(Math.max(free, scan - lead));
            final long st = System.nanoTime();
            drawDue = t0 + (long) ((y0 + y1) * 0.5 * lineNs);
            raceTarget = raceFbo;
            bandY0 = hgt - y1;
            bandY1 = hgt - y0;
            try {
                HitchWorld.prepareHud(drawDue);
                draw(s, false);
                bandCut(0, s.w);
                HitchWorld.drawHud(drawDue);
            } finally {
                drawDue = 0L;
                raceTarget = 0;
                bandY0 = -1;
                GL11C.glDisable(GL_SCISSOR_TEST);
            }
            final long od = System.nanoTime();
            if (out == OUT_FRONT) {
                blit.invoke(
                        raceFbo,
                        0,
                        0,
                        hgt - y1,
                        s.w,
                        hgt - y0,
                        0,
                        hgt - y1,
                        s.w,
                        hgt - y0,
                        GL_COLOR_BUFFER_BIT,
                        GL_NEAREST);
                GL11C.glFlush();
                fenceWait(50_000_000L);
            } else if (out == OUT_SWAP) {
                blit.invoke(
                        raceFbo,
                        0,
                        0,
                        0,
                        s.w,
                        s.h,
                        0,
                        0,
                        s.w,
                        s.h,
                        GL_COLOR_BUFFER_BIT,
                        GL_NEAREST);
                surface.swapBuffers();
            } else if (ScanOut.state == 1) {
                try {
                    ScanOut.band(raceTex, y0, y1);
                } catch (Throwable t) {
                    ScanOut.fail(t);
                }
            }
            final long done = System.nanoTime();
            free = done;
            worst = Math.max(worst, done - st);
            if (out <= OUT_SWAP && c2Phase == out + 1) {
                c2Ns[out] += done - od;
                c2N[out]++;
            }
        }
        if (!raceOff) {
            evalRefreshes++;
            evalBands += bands;
            if (evalRefreshes >= 150) {
                final double avg = evalBands / (double) evalRefreshes;
                if (avg < 3.0) {
                    raceOff = true;
                }
                evalRefreshes = -1_000_000_000L;
            }
        }
        if (worst > 0L) {
            final long want = (long) (worst * 1.25) + 150_000L;
            raceLeadNs =
                    raceLeadNs < 0L || want > raceLeadNs
                            ? want
                            : (long) (raceLeadNs * 0.95 + want * 0.05);
        }
    }

    private static final float[] aimM = new float[9];

    private static float[] aimNow(Slot s, double picYaw, double picPitch) {
        final net.minecraft.client.options.GameOptions o =
                net.minecraft.client.Minecraft.getInstance().options;
        final float sf = o.mouseSensitivity * 0.6F + 0.2F;
        final double k = sf * sf * sf * 8.0 * 0.15;
        final double yawNow = s.yaw + (s.turnable ? (RawMouse.x() - s.rawX) * k : 0.0);
        final double pitchNow =
                Math.max(
                        -90.0,
                        Math.min(
                                90.0,
                                s.pitch
                                        + (s.turnable
                                                ? (RawMouse.y() - s.rawY)
                                                        * k
                                                        * (o.invertMouseY ? -1.0 : 1.0)
                                                : 0.0)));
        final double[] m =
                mul(
                        mul(rx(Math.toRadians(picPitch)), ry(Math.toRadians(picYaw - yawNow))),
                        rx(Math.toRadians(-pitchNow)));
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                aimM[c * 3 + r] = (float) m[r * 3 + c];
            }
        }
        return aimM;
    }

    private static boolean chasePicture(Slot s, long due) throws Throwable {
        drawDue = due;
        raceTarget = raceFbo;
        bandY0 = -1;
        try {
            HitchWorld.prepareHud(drawDue);
            draw(s, false);
            HitchWorld.drawHud(drawDue);
        } finally {
            drawDue = 0L;
            raceTarget = 0;
        }
        double ty = Math.tan(Math.toRadians(s.fov) / 2.0), tx = ty * s.w / (double) s.h;
        if (s.mats) {
            tx = 1.0 / s.pj[0];
            ty = 1.0 / s.pj[5];
        }
        return ScanOut.publish(
                warpTex,
                s.bw,
                s.bh,
                raceTex,
                (float) tx,
                (float) ty,
                (float) s.om,
                s.vrect,
                drawYaw,
                drawPitch,
                aimNow(s, drawYaw, drawPitch));
    }

    private static boolean chaseHave;

    private static boolean chaseRefresh(Slot s, long t0, double period, double lineNs)
            throws Throwable {
        if (!chaseHave) {
            chaseHave = chasePicture(s, t0);
            if (!chaseHave) {
                return false;
            }
        }
        final int bands = Math.max(16, Math.min(256, (int) Math.ceil(s.h / 7.0)));
        if (!ScanOut.chase(t0, lineNs, bands)) {
            return false;
        }
        final long fullLead = raceLeadNs < 0L ? 2_000_000L : raceLeadNs;
        final int nFull = (int) Math.max(1L, Math.min(8L, (long) (period * 0.5 / fullLead)));
        final long end = t0 + (long) (period * RACE_ACTIVE);
        long worst = 0L;
        for (int i = 0; i < nFull && !stop; i++) {
            final long start = t0 + (long) (i * period / nFull) - fullLead;
            while (System.nanoTime() < start && !stop) {
                ScanOut.aim(aimNow(s, ScanOut.picYaw(), ScanOut.picPitch()));
                LockSupport.parkNanos(100_000L);
            }
            final long st = System.nanoTime();
            if (!chasePicture(s, t0 + (long) ((i + 0.5) * period / nFull))) {
                chaseHave = false;
                break;
            }
            worst = Math.max(worst, System.nanoTime() - st);
        }
        while (System.nanoTime() < end && !stop) {
            ScanOut.aim(aimNow(s, ScanOut.picYaw(), ScanOut.picPitch()));
            LockSupport.parkNanos(100_000L);
        }
        if (worst > 0L) {
            final long want = (long) (worst * 1.25) + 300_000L;
            raceLeadNs =
                    raceLeadNs < 0L || want > raceLeadNs
                            ? want
                            : (long) (raceLeadNs * 0.95 + want * 0.05);
        }
        ScanOut.lateBands();
        return true;
    }

    private static void raceTest(Slot s) {
        if (!Native.LINUX || x11Win == 0L || s.gui || !s.worldValid || !grabbed) {
            return;
        }
        final long now = System.nanoTime();
        if (now < raceTestAt) {
            return;
        }
        raceTestAt = now + 2_000_000_000L;
        try {
            if (namedDrawBuffer == null) {
                namedDrawBuffer =
                        h(
                                "GL45C",
                                "glNamedFramebufferDrawBuffer",
                                void.class,
                                int.class,
                                int.class);
            }
            if (scissorH == null) {
                scissorH =
                        h(
                                "GL11C",
                                "glScissor",
                                void.class,
                                int.class,
                                int.class,
                                int.class,
                                int.class);
            }
            if (clearBufferfv == null) {
                clearBufferfv =
                        h(
                                "GL30C",
                                "glClearBufferfv",
                                void.class,
                                int.class,
                                int.class,
                                float[].class);
            }
            final float[][] cols = {{1.0F, 0.0F, 1.0F, 1.0F}, {0.0F, 1.0F, 1.0F, 1.0F}};
            final int[][] want = {{255, 0, 255}, {0, 255, 255}};
            final double[] delayMs = {-1.0, -1.0};
            int got = -1;
            for (int k = 0; k < 2; k++) {
                namedDrawBuffer.invoke(0, 0x0404);
                GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
                GL11C.glEnable(GL_SCISSOR_TEST);
                scissorH.invoke(0, s.h - 16, 16, 16);
                clearBufferfv.invoke(0x1800, 0, cols[k]);
                GL11C.glDisable(GL_SCISSOR_TEST);
                GL11C.glFlush();
                namedDrawBuffer.invoke(0, 0x0405);
                fenceWait(50_000_000L);
                final long t0 = System.nanoTime();
                while (System.nanoTime() - t0 < 40_000_000L) {
                    got = BeamRace.pixel(x11Win, 4, 4);
                    if (got == -1) {
                        if (++raceTries >= 10) {
                            BeamRace.front = -1;
                        }
                        return;
                    }
                    if (BeamRace.near(got, want[k][0], want[k][1], want[k][2])) {
                        delayMs[k] = (System.nanoTime() - t0) / 1.0e6;
                        break;
                    }
                    LockSupport.parkNanos(500_000L);
                }
            }
            final boolean seen = delayMs[0] >= 0.0 && delayMs[1] >= 0.0;
            final boolean direct = seen && Math.max(delayMs[0], delayMs[1]) < 2.5;
            BeamRace.front = direct ? 1 : -1;
        } catch (Throwable t) {
            BeamRace.front = -1;
            Apex.LOG.warn("Beam racing: the self-test failed; off", t);
        }
    }

    private static void retryTest() {
        testTries++;
        nextTestAt = System.nanoTime() + (testTries >= 20 ? 30_000_000_000L : 3_000_000_000L);
    }

    private static volatile long x11Win;
    private static boolean guiThis, guiCur;
    private static int guiScale, guiMouseX, guiMouseY, guiSlotN, guiCurOffX, guiCurOffY;
    private static final int[] guiSlots = new int[2 * 192];
    private static MethodHandle clearBufferfv;

    public static boolean guiLatch() {
        return (active && bound && !dead) && progGui != 0;
    }

    public static void guiBegin(
            net.minecraft.client.gui.screen.Screen screen,
            net.minecraft.inventory.menu.InventoryMenu menu,
            int left,
            int top,
            int mouseX,
            int mouseY) {
        if (!guiLatch()) {
            return;
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        cacheFor(screen);
        guiThis = true;
        guiCur = false;
        guiScale = new net.minecraft.client.render.Window(mc).getScale();
        guiW = screen.width;
        guiH = screen.height;
        guiMouseX = mouseX;
        guiMouseY = mouseY;
        guiHeldNone = mc.player == null || mc.player.inventory.getCursorStack() == null;
        int n = 0, rendered = 0;
        final long budgetEnd = System.nanoTime() + 600_000L;
        if (menu != null) {
            for (int pass = 0; pass < 2; pass++) {
                for (Object o : menu.slots) {
                    if (!(o instanceof net.minecraft.inventory.slot.InventorySlot sl)
                            || !sl.isActive()) {
                        continue;
                    }
                    final int sx = sl.x + left, sy = sl.y + top;
                    final boolean under =
                            mouseX >= sx - 1
                                    && mouseX < sx + 17
                                    && mouseY >= sy - 1
                                    && mouseY < sy + 17;
                    if (pass == 0) {
                        if (under && sl.hasStack() && (rendered == 0)) {
                            tip(screen, sl, mc);
                            rendered++;
                        }
                        continue;
                    }
                    if (n >= 192) {
                        break;
                    }
                    guiSlots[n * 2] = sx;
                    guiSlots[n * 2 + 1] = sy;
                    Tip t = null;
                    if (sl.hasStack()) {
                        t = tips.get(sl);
                        final net.minecraft.item.ItemStack st = sl.getStack();
                        if ((t == null || t.key != key(st))
                                && rendered < 3
                                && System.nanoTime() < budgetEnd) {
                            t = tip(screen, sl, mc);
                            rendered++;
                        } else if (t != null && t.key != key(st)) {
                            t = null;
                        }
                    }
                    guiTipTex[n] = t == null ? 0 : t.tex;
                    guiTipW[n] = t == null ? 0 : t.iw;
                    guiTipH[n] = t == null ? 0 : t.ih;
                    n++;
                }
            }
        }
        guiSlotN = n;
    }

    private static final class Tip {
        int key, tex, iw, ih;
    }

    private static final class Btn {
        String key;
        int tex;
    }

    private static Object cacheScreen;
    private static final java.util.IdentityHashMap<Object, Tip> tips =
            new java.util.IdentityHashMap<>();
    private static final java.util.IdentityHashMap<Object, Btn> btns =
            new java.util.IdentityHashMap<>();
    private static final java.util.ArrayDeque<long[]> retired = new java.util.ArrayDeque<>();
    private static int offFbo, guiW, guiH, guiBtnN;
    private static boolean guiHeldNone;
    private static final int[] guiTipTex = new int[192],
            guiTipW = new int[192],
            guiTipH = new int[192];
    private static final int[] guiBtnRect = new int[4 * 64], guiBtnTex = new int[64];

    private static int key(net.minecraft.item.ItemStack st) {
        return System.identityHashCode(st) * 31 + st.size * 7 + st.getMetadata();
    }

    private static void retire(int tex) {
        if (tex != 0) {
            retired.add(new long[] {tex, System.nanoTime() + 1_000_000_000L});
        }
    }

    private static void retireOld() {
        final long now = System.nanoTime();
        while (!retired.isEmpty() && retired.peek()[1] < now) {
            dev.apex.gl.Del.texture((int) retired.poll()[0]);
        }
    }

    private static void cacheFor(Object screen) {
        if (screen == cacheScreen) {
            return;
        }
        cacheScreen = screen;
        for (Tip t : tips.values()) {
            retire(t.tex);
        }
        for (Btn b : btns.values()) {
            retire(b.tex);
        }
        tips.clear();
        btns.clear();
    }

    private static int newTex(int fmt, int w, int h) throws Throwable {
        final int t = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(t, 1, fmt, w, h);
        GL45C.glTextureParameteri(t, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        GL45C.glTextureParameteri(t, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        return t;
    }

    public static boolean offscreen;

    private static void renderInto(int tex, int gx, int gy, int gh, Runnable draw)
            throws Throwable {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final int sc = guiScale, w = mc.width, hh = mc.height;
        if (offFbo == 0) {
            offFbo = (int) GL45C.glCreateFramebuffers();
        }
        if (clearBufferfv == null) {
            clearBufferfv =
                    h("GL30C", "glClearBufferfv", void.class, int.class, int.class, float[].class);
        }
        GL45C.glNamedFramebufferTexture(offFbo, GL_COLOR_ATTACHMENT0, tex, 0);
        GL30C.glBindFramebuffer(GL_FRAMEBUFFER, offFbo);
        GL11C.glViewport(-gx * sc, -(hh - (gy + gh) * sc), w, hh);
        clearBufferfv.invoke(0x1800, 0, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
        offscreen = true;
        try {
            draw.run();
        } finally {
            offscreen = false;
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, mc.getRenderTarget().frameBufferId);
            GL11C.glViewport(0, 0, w, hh);
        }
    }

    private static Tip tip(
            net.minecraft.client.gui.screen.Screen screen,
            net.minecraft.inventory.slot.InventorySlot sl,
            net.minecraft.client.Minecraft mc) {
        try {
            final net.minecraft.item.ItemStack st = sl.getStack();
            if (st == null || mc.player == null) {
                return null;
            }
            final int k0 = key(st);
            Tip t = tips.get(sl);
            if (t != null && t.key == k0) {
                return t;
            }
            final java.util.List<String> lines =
                    st.getTooltip(mc.player, mc.options.advancedItemTooltips);
            if (lines == null || lines.isEmpty()) {
                return null;
            }
            int iw = 0;
            for (String line : lines) {
                iw = Math.max(iw, mc.textRenderer.getWidth(line));
            }
            final int ih = 8 + (lines.size() > 1 ? 2 + (lines.size() - 1) * 10 : 0);
            if (4 + iw > screen.width || 4 + ih + 6 > screen.height) {
                return null;
            }
            final int tex = newTex(GL_RGBA8, (iw + 8) * guiScale, (ih + 8) * guiScale);
            renderInto(
                    tex,
                    0,
                    0,
                    ih + 8,
                    () -> ((dev.apex.mixin.ScreenTooltipInvoker) screen).nyxel$tooltip(st, -8, 16));
            if (t == null) {
                t = new Tip();
                tips.put(sl, t);
            } else {
                retire(t.tex);
            }
            t.key = k0;
            t.tex = tex;
            t.iw = iw;
            t.ih = ih;
            return t;
        } catch (Throwable e) {
            return null;
        }
    }

    public static boolean tooltipShown(net.minecraft.item.ItemStack st) {
        if (!guiLatch() || !guiThis || st == null) {
            return false;
        }
        for (Tip t : tips.values()) {
            if (t.key == key(st) && t.tex != 0) {
                return true;
            }
        }
        return false;
    }

    public static boolean button(
            net.minecraft.client.gui.screen.Screen screen,
            net.minecraft.client.gui.widget.ButtonWidget b,
            Runnable hovered) {
        if (!guiLatch()
                || (b.getClass() != net.minecraft.client.gui.widget.ButtonWidget.class
                        && b.getClass()
                                != net.minecraft.client.gui.widget.OptionButtonWidget.class)) {
            return false;
        }
        if (!b.visible) {
            return true;
        }
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        cacheFor(screen);
        guiThis = true;
        guiScale = new net.minecraft.client.render.Window(mc).getScale();
        guiW = screen.width;
        guiH = screen.height;
        if (!b.active || guiBtnN >= 64 || guiScale > 8) {
            return true;
        }
        try {
            final int bw = ((dev.apex.mixin.ButtonHoverAccessor) b).nyxel$width(),
                    bh = ((dev.apex.mixin.ButtonHoverAccessor) b).nyxel$height();
            final String k = b.message + "|" + bw + "x" + bh;
            Btn e = btns.get(b);
            if (e == null || !e.key.equals(k)) {
                final int tex = newTex(GL_RGBA8, bw * guiScale, bh * guiScale);
                final int bx = b.x, by = b.y;
                b.x = 0;
                b.y = 0;
                try {
                    renderInto(tex, 0, 0, bh, hovered);
                } finally {
                    b.x = bx;
                    b.y = by;
                }
                if (e == null) {
                    e = new Btn();
                    btns.put(b, e);
                } else {
                    retire(e.tex);
                }
                e.key = k;
                e.tex = tex;
            }
            final int j = guiBtnN * 4;
            guiBtnRect[j] = b.x;
            guiBtnRect[j + 1] = b.y;
            guiBtnRect[j + 2] = bw;
            guiBtnRect[j + 3] = bh;
            guiBtnTex[guiBtnN] = e.tex;
            guiBtnN++;
        } catch (Throwable t) {
            return false;
        }
        return true;
    }

    public static boolean cursorItem(int x, int y, int left, int top, Runnable draw) {
        if (!guiLatch() || !guiThis) {
            return false;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final Slot s = drawSlot();
            final int scale = guiScale;
            if (s == null || scale > 8) {
                return false;
            }
            final int size = 18 * scale;
            if (s.curFbo == 0 || s.curFboSize != size) {
                if (s.curFbo != 0) {
                    GL30C.glDeleteFramebuffers(s.curFbo);
                    dev.apex.gl.Del.texture(s.curTex);
                    GL30C.glDeleteRenderbuffers(s.curDepth);
                }
                s.curTex = newTex(GL_RGBA8, size, size);
                s.curDepth = (int) GL45C.glCreateRenderbuffers();
                GL45C.glNamedRenderbufferStorage(s.curDepth, GL_DEPTH_COMPONENT24, size, size);
                s.curFbo = fboOf(s.curTex, 0);
                GL45C.glNamedFramebufferRenderbuffer(
                        s.curFbo, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, s.curDepth);
                s.curFboSize = size;
                if (clearBufferfv == null) {
                    clearBufferfv =
                            h(
                                    "GL30C",
                                    "glClearBufferfv",
                                    void.class,
                                    int.class,
                                    int.class,
                                    float[].class);
                }
            }
            final int ix = x + left,
                    iy = y + top,
                    px0 = ix * scale,
                    py0 = iy * scale,
                    w = mc.width,
                    hh = mc.height;
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, s.curFbo);
            GL11C.glViewport(-px0, -(hh - py0 - size), w, hh);
            com.mojang.blaze3d.platform.GlStateManager.depthMask(true);
            clearBufferfv.invoke(0x1800, 0, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
            clearBufferfv.invoke(0x1801, 0, new float[] {1.0F});
            try {
                draw.run();
            } finally {
                GL30C.glBindFramebuffer(GL_FRAMEBUFFER, mc.getRenderTarget().frameBufferId);
                GL11C.glViewport(0, 0, w, hh);
            }
            guiCurOffX = ix - guiMouseX;
            guiCurOffY = iy - guiMouseY;
            s.curSize = size;
            guiCur = true;
            return true;
        } catch (Throwable t) {
            off(t);
            return false;
        }
    }

    static final class Atlas {
        static final String CHARS;

        static {
            final StringBuilder b = new StringBuilder();
            for (char c = 32; c < 127; c++) {
                b.append(c);
            }
            b.append("АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюяЄІЇҐєіїґ");
            CHARS = b.toString();
        }

        static final int CELL = 12, COLS = 16;
        int tex, color, scale;
        final int[] adv = new int[CHARS.length()];
    }

    private static final java.util.Map<Long, Atlas> atlases = new java.util.HashMap<>();
    private static boolean fField, fBar, fEcho, sDrag;
    private static int fX, fY, fLimit, fFont, sX, sY, sW, knobTex;
    private static Atlas fAtlas;
    private static Object sOpt;
    private static volatile long keyMark;

    public static void keyRead(char c, int key) {
        if (!active) {
            return;
        }
        RawMouse.consume(
                key == 14 ? -1 : key == 28 || key == 156 || key == 1 ? -2 : c >= 32 ? c : 0);
    }

    private static Object fWho;
    private static long fSince;

    public static boolean field(
            Object who,
            net.minecraft.client.render.TextRenderer tr,
            int caretX,
            int caretY,
            boolean bar,
            boolean echo,
            int color,
            int limit) {
        if (!guiLatch()) {
            return false;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final net.minecraft.client.gui.screen.Screen sc = mc.screen;
            if (sc == null) {
                return false;
            }
            guiThis = true;
            guiScale = new net.minecraft.client.render.Window(mc).getScale();
            guiW = sc.width;
            guiH = sc.height;
            fAtlas = atlas(tr, color);
            if (who != fWho) {
                fWho = who;
                fSince = System.nanoTime();
            }
            fField = true;
            fBar = bar;
            fEcho = echo;
            fX = caretX;
            fY = caretY;
            fLimit = limit;
            fFont = tr.fontHeight;
            return true;
        } catch (Throwable t) {
            fField = false;
            return false;
        }
    }

    private static Atlas atlas(net.minecraft.client.render.TextRenderer tr, int color)
            throws Throwable {
        final long k = ((long) color << 8) | guiScale;
        Atlas a = atlases.get(k);
        if (a != null) {
            return a;
        }
        a = new Atlas();
        a.color = color;
        a.scale = guiScale;
        final int rows = (Atlas.CHARS.length() + Atlas.COLS - 1) / Atlas.COLS;
        a.tex = newTex(GL_RGBA8, Atlas.COLS * Atlas.CELL * guiScale, rows * Atlas.CELL * guiScale);
        final Atlas at = a;
        renderInto(
                a.tex,
                0,
                0,
                rows * Atlas.CELL,
                () -> {
                    for (int i = 0; i < Atlas.CHARS.length(); i++) {
                        final String c = String.valueOf(Atlas.CHARS.charAt(i));
                        tr.drawWithShadow(
                                c,
                                (i % Atlas.COLS) * Atlas.CELL,
                                (i / Atlas.COLS) * Atlas.CELL,
                                color);
                        at.adv[i] = tr.getWidth(c);
                    }
                });
        atlases.put(k, a);
        return a;
    }

    public static boolean sliderKnob(
            net.minecraft.client.gui.widget.ButtonWidget b, boolean dragging, Object option) {
        if (!guiLatch() || !dragging || !b.visible) {
            return false;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.screen == null) {
                return false;
            }
            guiThis = true;
            guiScale = new net.minecraft.client.render.Window(mc).getScale();
            guiW = mc.screen.width;
            guiH = mc.screen.height;
            if (knobTex == 0) {
                knobTex = newTex(GL_RGBA8, 8 * guiScale, 20 * guiScale);
                renderInto(
                        knobTex,
                        0,
                        0,
                        20,
                        () -> {
                            b.drawTexture(0, 0, 0, 66, 4, 20);
                            b.drawTexture(4, 0, 196, 66, 4, 20);
                        });
            }
            sDrag = true;
            sOpt = option;
            sX = b.x;
            sY = b.y;
            sW = ((dev.apex.mixin.ButtonHoverAccessor) b).nyxel$width();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static long panFrame = -1;

    public static void panoramaBackground() {
        if (!guiLatch()) {
            return;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final RenderTarget rt = mc.getRenderTarget();
            if (RING[0] == null || rt.width != ringW || rt.height != ringH) {
                return;
            }
            final Slot s = drawSlot();
            if (s == null) {
                return;
            }
            blit.invoke(
                    rt.frameBufferId,
                    s.worldFbo,
                    0,
                    0,
                    s.w,
                    s.h,
                    s.om,
                    s.om,
                    s.om + s.w,
                    s.om + s.h,
                    GL_COLOR_BUFFER_BIT,
                    GL_NEAREST);
            s.vrect[0] = s.om;
            s.vrect[1] = s.om;
            s.vrect[2] = s.om + s.w;
            s.vrect[3] = s.om + s.h;
            s.t0 = System.nanoTime();
            panFrame = frameNo;
        } catch (Throwable t) {
            off(t);
        }
    }

    private static int progGui, uGRect, uGSize, uGMode, uGCol;
    private static final int[] PTR = new int[2];
    private static int uGUvr;

    private static final String VS_GUI =
            "#version 150\n"
                    + "uniform vec4 rect; uniform vec2 size; out vec2 uv;\n"
                    + "void main() { vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)); uv = c;"
                    + " gl_Position = vec4(mix(rect.xy, rect.zw, c) / size * 2.0 - 1.0, 0.0, 1.0); }\n";
    private static final String FS_GUI =
            "#version 150\n"
                    + "uniform sampler2D tex; uniform int mode; uniform vec4 col; uniform vec4 uvr; in vec2 uv; out vec4 color;\n"
                    + "void main() { color = mode == 0 ? vec4(1.0, 1.0, 1.0, 0.5) : mode == 2 ? col"
                    + " : texture(tex, mode == 3 ? mix(uvr.xy, uvr.zw, uv) : uv); }\n";

    private static void initGui() {
        try {
            progGui = program(VS_GUI, FS_GUI);
            GL20C.glUseProgram(progGui);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progGui, (CharSequence) "tex"), 0);
            uGRect = (int) GL20C.glGetUniformLocation(progGui, (CharSequence) "rect");
            uGSize = (int) GL20C.glGetUniformLocation(progGui, (CharSequence) "size");
            uGMode = (int) GL20C.glGetUniformLocation(progGui, (CharSequence) "mode");
            uGCol = (int) GL20C.glGetUniformLocation(progGui, (CharSequence) "col");
            uGUvr = (int) GL20C.glGetUniformLocation(progGui, (CharSequence) "uvr");
            GL20C.glUseProgram(0);
        } catch (Throwable t) {
            progGui = 0;
        }
    }

    private static void texQuad(int tex, float x0, float y0, float x1, float y1) throws Throwable {
        bindUnit(0, tex);
        GL13C.glActiveTexture(GL_TEXTURE0);
        GL11C.glBlendFunc(1, 771);
        GL20C.glUniform1i(uGMode, 1);
        uniform4f(uGRect, x0, y0, x1, y1);
        GL11C.glDrawArrays(5, 0, 4);
    }

    private static void guiOverlay(Slot s) throws Throwable {
        if (!s.gui || progGui == 0) {
            return;
        }
        final int sc = Math.max(1, s.guiScale);
        int gx = s.guiMouseX, gy = s.guiMouseY;
        if (RawMouse.Pointer.query(x11Win, PTR)) {
            gx = Math.floorDiv(PTR[0], sc);
            gy = Math.floorDiv(PTR[1], sc);
        }
        final int hh = s.h;
        GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
        GL11C.glViewport(0, 0, s.w, hh);
        GL11C.glDisable(GL_DEPTH_TEST);
        GL11C.glDisable(GL_CULL_FACE);
        GL11C.glDisable(GL_SCISSOR_TEST);
        GL11C.glEnable(GL_BLEND);
        GL20C.glUseProgram(progGui);
        GL30C.glBindVertexArray(vao);
        GL20C.glUniform2f(uGSize, (float) s.w, (float) hh);
        for (int i = 0; i < s.btnN; i++) {
            final int bx = s.btnRect[i * 4],
                    by = s.btnRect[i * 4 + 1],
                    bw = s.btnRect[i * 4 + 2],
                    bh = s.btnRect[i * 4 + 3];
            if (gx >= bx && gy >= by && gx < bx + bw && gy < by + bh) {
                texQuad(s.btnTex[i], bx * sc, hh - (by + bh) * sc, (bx + bw) * sc, hh - by * sc);
                break;
            }
        }
        int under = -1;
        for (int i = 0; i < s.slotN; i++) {
            final int sx = s.slotXY[i * 2], sy = s.slotXY[i * 2 + 1];
            if (gx >= sx - 1 && gx < sx + 17 && gy >= sy - 1 && gy < sy + 17) {
                GL11C.glBlendFunc(770, 771);
                GL20C.glUniform1i(uGMode, 0);
                uniform4f(uGRect, sx * sc, hh - (sy + 16) * sc, (sx + 16) * sc, hh - sy * sc);
                GL11C.glDrawArrays(5, 0, 4);
                under = i;
                break;
            }
        }
        if (s.curValid && s.curTex != 0) {
            final int ix = (gx + s.curOffX) * sc, iy = (gy + s.curOffY) * sc, size = s.curSize;
            texQuad(s.curTex, ix, hh - iy - size, ix + size, hh - iy);
        }
        if (s.sliderDrag && knobTex != 0) {
            float v =
                    Math.max(
                            0.0F,
                            Math.min(
                                    1.0F,
                                    (gx - (s.sliderX + 4)) / (float) Math.max(1, s.sliderW - 8)));
            if (s.sliderOpt instanceof net.minecraft.client.options.GameOptions.Option o) {
                v = o.normalize(o.denormalize(v));
            }
            final int kx = s.sliderX + (int) (v * (s.sliderW - 8));
            texQuad(
                    knobTex,
                    kx * sc,
                    hh - (s.sliderY + 20) * sc,
                    (kx + 8) * sc,
                    hh - s.sliderY * sc);
        }
        if (s.field && s.atlas != null) {
            final Atlas a = s.atlas;
            int x = s.fieldX, echoW = 0;
            if (s.fieldEcho && RawMouse.keysOk()) {
                final StringBuilder typed = new StringBuilder();
                final long nowK = System.nanoTime();
                for (long q = s.keyMark + 1, top = RawMouse.keySeq(); q <= top; q++) {
                    final long kt = RawMouse.keyTime(q);
                    if (kt < s.fieldSince || nowK - kt > 1_500_000_000L) {
                        continue;
                    }
                    final int c = RawMouse.key(q);
                    if (c == -1) {
                        if (typed.length() > 0) {
                            typed.setLength(typed.length() - 1);
                        }
                    } else if (c == -2) {
                        typed.setLength(0);
                        break;
                    } else if (c > 0) {
                        typed.append((char) c);
                    }
                }
                final int rows = (Atlas.CHARS.length() + Atlas.COLS - 1) / Atlas.COLS;
                final float tw = Atlas.COLS * Atlas.CELL, th = rows * Atlas.CELL;
                int px = x - 1;
                bindUnit(0, a.tex);
                GL13C.glActiveTexture(GL_TEXTURE0);
                GL11C.glBlendFunc(1, 771);
                GL20C.glUniform1i(uGMode, 3);
                for (int i = 0; i < typed.length(); i++) {
                    final int idx = Atlas.CHARS.indexOf(typed.charAt(i));
                    if (idx < 0 || px + a.adv[idx] > s.fieldLimit) {
                        break;
                    }
                    final int cx = (idx % Atlas.COLS) * Atlas.CELL,
                            cy = (idx / Atlas.COLS) * Atlas.CELL;
                    final float u0 = cx / tw,
                            u1 = (cx + Atlas.CELL) / tw,
                            v1 = 1.0F - cy / th,
                            v0 = 1.0F - (cy + Atlas.CELL) / th;
                    uniform4f(uGUvr, u0, v0, u1, v1);
                    uniform4f(
                            uGRect,
                            px * sc,
                            hh - (s.fieldY + Atlas.CELL) * sc,
                            (px + Atlas.CELL) * sc,
                            hh - s.fieldY * sc);
                    GL11C.glDrawArrays(5, 0, 4);
                    px += a.adv[idx];
                    echoW += a.adv[idx];
                }
            }
            if ((System.nanoTime() / 300_000_000L) % 2L == 0L) {
                x += echoW;
                if (s.fieldBar) {
                    GL20C.glUniform1i(uGMode, 2);
                    GL11C.glBlendFunc(770, 771);
                    uniform4f(uGCol, 0xD0 / 255.0F, 0xD0 / 255.0F, 0xD0 / 255.0F, 1.0F);
                    uniform4f(
                            uGRect,
                            x * sc,
                            hh - (s.fieldY + 1 + s.fieldFont) * sc,
                            (x + 1) * sc,
                            hh - (s.fieldY - 1) * sc);
                    GL11C.glDrawArrays(5, 0, 4);
                } else {
                    final int idx = Atlas.CHARS.indexOf('_');
                    final int rows = (Atlas.CHARS.length() + Atlas.COLS - 1) / Atlas.COLS;
                    final float tw = Atlas.COLS * Atlas.CELL, th = rows * Atlas.CELL;
                    final int cx = (idx % Atlas.COLS) * Atlas.CELL,
                            cy = (idx / Atlas.COLS) * Atlas.CELL;
                    bindUnit(0, a.tex);
                    GL13C.glActiveTexture(GL_TEXTURE0);
                    GL11C.glBlendFunc(1, 771);
                    GL20C.glUniform1i(uGMode, 3);
                    uniform4f(
                            uGUvr,
                            cx / tw,
                            1.0F - (cy + Atlas.CELL) / th,
                            (cx + Atlas.CELL) / tw,
                            1.0F - cy / th);
                    uniform4f(
                            uGRect,
                            x * sc,
                            hh - (s.fieldY + Atlas.CELL) * sc,
                            (x + Atlas.CELL) * sc,
                            hh - s.fieldY * sc);
                    GL11C.glDrawArrays(5, 0, 4);
                }
            }
        }
        if (under >= 0 && s.heldNone && s.tipTex[under] != 0) {
            final int iw = s.tipW[under], ih = s.tipH[under];
            int l1 = gx + 12, i2 = gy - 12;
            if (l1 + iw > s.guiW) {
                l1 -= 28 + iw;
            }
            if (i2 + ih + 6 > s.guiH) {
                i2 = s.guiH - ih - 6;
            }
            final int x0 = (l1 - 4) * sc, y0 = (i2 - 4) * sc, w = (iw + 8) * sc, h = (ih + 8) * sc;
            texQuad(s.tipTex[under], x0, hh - y0 - h, x0 + w, hh - y0);
        }
        GL11C.glDisable(GL_BLEND);
        GL30C.glBindVertexArray(0);
        GL20C.glUseProgram(0);
    }

    private static void blitFrame(Slot s) throws Throwable {
        if (s.presFbo == 0) {
            s.presFbo = (int) GL45C.glCreateFramebuffers();
        }
        GL45C.glNamedFramebufferTexture(s.presFbo, GL_COLOR_ATTACHMENT0, 0, 0);
        GL45C.glNamedFramebufferTexture(s.presFbo, GL_COLOR_ATTACHMENT0, s.tex, 0);
        s.presFboTex = s.tex;
        blit.invoke(s.presFbo, 0, 0, 0, s.w, s.h, 0, 0, s.w, s.h, GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    private static volatile double panRate = Double.NaN;
    private static int panTries,
            panRef,
            panRefFbo,
            panSrcFbo,
            panW,
            panH,
            progSad,
            uSSize,
            sadFbo,
            sadTex;
    private static long panRefAt;
    private static java.nio.ByteBuffer sadOut;
    private static final int SAD_N = 193;

    private static final String FS_SAD =
            "#version 150\n"
                    + "uniform sampler2D ref; uniform sampler2D cur; uniform vec2 size; uniform vec2 off; uniform vec4 vrect; out vec4 color;\n"
                    + "void main() {\n"
                    + "  float shift = floor(gl_FragCoord.x) - 96.0; float sum = 0.0;\n"
                    + "  for (int iy = 0; iy < 8; iy++) for (int ix = 0; ix < 32; ix++) {\n"
                    + "    vec2 p = off + vec2(0.15 + 0.7 * float(ix) / 31.0, 0.3 + 0.4 * float(iy) / 7.0) * size;\n"
                    + "    vec3 a = texelFetch(ref, ivec2(p), 0).rgb;\n"
                    + "    vec3 b = texelFetch(cur, ivec2(clamp(p + vec2(shift, 0.0), vrect.xy, vrect.zw - 1.0)), 0).rgb;\n"
                    + "    sum += dot(abs(a - b), vec3(1.0));\n"
                    + "  }\n"
                    + "  color = vec4(sum / 256.0, 0.0, 0.0, 1.0);\n"
                    + "}\n";

    private static void panoramaMeasure(Slot s) {
        try {
            if (progSad == 0) {
                progSad = program(VS, FS_SAD);
                GL20C.glUseProgram(progSad);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progSad, (CharSequence) "ref"), 1);
                GL20C.glUniform1i(
                        (int) GL20C.glGetUniformLocation(progSad, (CharSequence) "cur"), 2);
                uSSize = (int) GL20C.glGetUniformLocation(progSad, (CharSequence) "size");
                uSOff = (int) GL20C.glGetUniformLocation(progSad, (CharSequence) "off");
                uSVrect = (int) GL20C.glGetUniformLocation(progSad, (CharSequence) "vrect");
                GL20C.glUseProgram(0);
                sadTex = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(sadTex, 1, 0x8814, SAD_N, 1);
                sadFbo = fboOf(sadTex, 0);
                sadOut =
                        java.nio.ByteBuffer.allocateDirect(SAD_N * 16)
                                .order(java.nio.ByteOrder.nativeOrder());
                panSrcFbo = (int) GL45C.glCreateFramebuffers();
            }
            if (panRef == 0 || panW != s.bw || panH != s.bh) {
                if (panRef != 0) {
                    dev.apex.gl.Del.texture(panRef);
                    GL30C.glDeleteFramebuffers(panRefFbo);
                }
                panRef = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(panRef, 1, GL_RGBA8, s.bw, s.bh);
                panRefFbo = fboOf(panRef, 0);
                panW = s.bw;
                panH = s.bh;
                panRefAt = 0L;
            }
            if (panRefAt == 0L) {
                GL45C.glNamedFramebufferTexture(panSrcFbo, GL_COLOR_ATTACHMENT0, 0, 0);
                GL45C.glNamedFramebufferTexture(panSrcFbo, GL_COLOR_ATTACHMENT0, s.worldTex, 0);
                blit.invoke(
                        panSrcFbo,
                        panRefFbo,
                        0,
                        0,
                        s.bw,
                        s.bh,
                        0,
                        0,
                        s.bw,
                        s.bh,
                        GL_COLOR_BUFFER_BIT,
                        GL_NEAREST);
                panRefAt = s.t0;
                return;
            }
            final double dt = (s.t0 - panRefAt) / 1.0e9;
            if (dt < 1.0) {
                return;
            }
            GL11C.glDisable(GL_BLEND);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, sadFbo);
            GL11C.glViewport(0, 0, SAD_N, 1);
            GL20C.glUseProgram(progSad);
            GL20C.glUniform2f(uSSize, (float) s.w, (float) s.h);
            GL20C.glUniform2f(uSOff, (float) s.om, (float) s.om);
            uniform4f(uSVrect, s.vrect[0], s.vrect[1], s.vrect[2], s.vrect[3]);
            bindUnit(1, panRef);
            bindUnit(2, s.worldTex);
            GL13C.glActiveTexture(GL_TEXTURE0);
            GL30C.glBindVertexArray(vao);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
            GL11C.glReadPixels(0, 0, SAD_N, 1, 6408, 0x1406, sadOut);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
            final float[] v = new float[SAD_N];
            int best = 0;
            for (int i = 0; i < SAD_N; i++) {
                v[i] = sadOut.getFloat(i * 16);
                if (v[i] < v[best]) {
                    best = i;
                }
            }
            final float[] sorted = v.clone();
            java.util.Arrays.sort(sorted);
            final float median = sorted[SAD_N / 2];
            if (best > 0 && best < SAD_N - 1 && v[best] < median * 0.5F) {
                panRate = (best - 96) / dt;
            } else {
                panTries++;
            }
            panRefAt = 0L;
        } catch (Throwable t) {
            panTries = 10;
        }
    }

    private static void drawPanorama(Slot s) throws Throwable {
        GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
        GL11C.glViewport(0, 0, s.w, s.h);
        GL11C.glDisable(GL_BLEND);
        GL11C.glDisable(GL_DEPTH_TEST);
        GL11C.glDisable(GL_SCISSOR_TEST);
        bindUnit(0, s.tex);
        bindUnit(1, s.worldTex);
        GL13C.glActiveTexture(GL_TEXTURE0);
        GL20C.glUseProgram(progLate);
        GL20C.glUniform2f(uLSize, (float) s.w, (float) s.h);
        worldUniforms(s, true);
        GL20C.glUniform1i(uLMode, 5);
        GL20C.glUniform1f(
                uLShift, (float) (panRate * Math.min(3.0, (System.nanoTime() - s.t0) / 1.0e9)));
        GL30C.glBindVertexArray(vao);
        GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
        GL30C.glBindVertexArray(0);
        GL20C.glUseProgram(0);
    }

    private static MethodHandle uniform4fH;

    private static void uniform4f(int loc, float a, float b, float c, float d) throws Throwable {
        if (uniform4fH == null) {
            uniform4fH =
                    h(
                            "GL20C",
                            "glUniform4f",
                            void.class,
                            int.class,
                            float.class,
                            float.class,
                            float.class,
                            float.class);
        }
        uniform4fH.invoke(loc, a, b, c, d);
    }

    private static void worldUniforms(Slot s, boolean onScreen) throws Throwable {
        GL20C.glUniform2f(uLBsize, (float) s.bw, (float) s.bh);
        GL20C.glUniform2f(uLOff, onScreen ? (float) s.om : 0.0F, onScreen ? (float) s.om : 0.0F);
        uniform4f(uLVrect, s.vrect[0], s.vrect[1], s.vrect[2], s.vrect[3]);
    }

    private static final float[] entMove = new float[ENT_MAX * 3], entRot = new float[ENT_MAX * 3];

    private static void entMotion(Slot s, TickSnap ts, double tsP, double t) {
        for (int i = 0; i < s.entCount; i++) {
            final int j = i * 3;
            entMove[j] = (float) (s.entVel[j] * t);
            entMove[j + 1] = (float) (s.entVel[j + 1] * t);
            entMove[j + 2] = (float) (s.entVel[j + 2] * t);
            entRot[j] = 0.0F;
            entRot[j + 1] = 0.0F;
            entRot[j + 2] = s.entNeck[i];
            final Object ref = s.entRef[i];
            if (ref == null || ts == null || ts.refs == null) {
                continue;
            }
            int k = -1;
            for (int q = 0; q < ts.refs.length; q++) {
                if (ts.refs[q] == ref) {
                    k = q;
                    break;
                }
            }
            if (k < 0) {
                continue;
            }
            double ex = lerpOn(ts.pos[k * 6], ts.pos[k * 6 + 3], tsP),
                    ey = lerpOn(ts.pos[k * 6 + 1], ts.pos[k * 6 + 4], tsP),
                    ez = lerpOn(ts.pos[k * 6 + 2], ts.pos[k * 6 + 5], tsP);
            final float pf = (float) Math.min(tsP, 1.0);
            float body = ts.yaw[k * 4] + wrapDeg(ts.yaw[k * 4 + 1] - ts.yaw[k * 4]) * pf;
            float head = ts.yaw[k * 4 + 2] + wrapDeg(ts.yaw[k * 4 + 3] - ts.yaw[k * 4 + 2]) * pf;
            final long nowP = System.nanoTime();
            if (ts.ids != null && nowP - s.publishedAt > 50_000_000L) {
                final double[] tg =
                        PacketTrack.target(
                                ts.ids[k], ts.pkt[k * 3], ts.pkt[k * 3 + 1], ts.pkt[k * 3 + 2]);
                if (tg != null) {
                    final double f =
                            Math.max(
                                    0.0,
                                    Math.min(
                                            1.0,
                                            (nowP - (long) tg[3]) * 20.0e-9 / 3.0 + 1.0 / 3.0));
                    final double cx = ts.pos[k * 6 + 3],
                            cy = ts.pos[k * 6 + 4],
                            cz = ts.pos[k * 6 + 5];
                    ex = cx + (tg[0] - cx) * f;
                    ey = cy + (tg[1] - cy) * f;
                    ez = cz + (tg[2] - cz) * f;
                }
                final PacketTrack.Track tr = PacketTrack.get(ts.ids[k]);
                if (tr != null) {
                    if (tr.hasYaw) {
                        body = body + wrapDeg(tr.yaw - body) * 0.5F;
                    }
                    if (tr.hasHead) {
                        head = tr.headYaw;
                    }
                }
            }
            entMove[j] = (float) (ex - s.entPos[j]);
            entMove[j + 1] = (float) (ey - s.entPos[j + 1]);
            entMove[j + 2] = (float) (ez - s.entPos[j + 2]);
            entRot[j] = (float) Math.toRadians(-wrapDeg(body - s.entYaw[i * 2]));
            entRot[j + 1] = (float) Math.toRadians(-wrapDeg(head - s.entYaw[i * 2 + 1]));
        }
        final double tk = t * 20.0;
        for (int i = 0; i < s.entCount; i++) {
            final float t0 = s.entItemT[i];
            if (Float.isNaN(t0)) {
                continue;
            }
            final int j = i * 3;
            final float spin = (float) (tk / 20.0);
            entRot[j] += spin;
            entRot[j + 1] += spin;
            final double h = s.entHover[i];
            entMove[j + 1] +=
                    (float) (0.1 * (Math.sin((t0 + tk) / 10.0 + h) - Math.sin(t0 / 10.0 + h)));
        }
    }

    private static final int FLOW_LEVELS = 4;
    private static int progLuma,
            progFlow,
            progMedian,
            uLuSize,
            uFlLvl,
            uFlTop,
            uFlRad,
            uFlSize,
            uMdSize;
    private static int lumaA,
            lumaB,
            lumaFboA,
            lumaFboB,
            lumaW,
            lumaH,
            pwFbo,
            pwTex,
            pwDepth,
            pwW,
            pwH,
            flowFinal,
            flowFinalFbo;
    private static final int[] flowTex = new int[FLOW_LEVELS],
            flowFbo = new int[FLOW_LEVELS],
            flowW = new int[FLOW_LEVELS],
            flowH = new int[FLOW_LEVELS];
    private static volatile Slot flowFor;
    private static double flowDt;
    private static boolean flowBroken;

    private static final String FS_LUMA =
            "#version 150\n"
                    + "uniform sampler2D src; uniform ivec2 srcSize; out vec4 o;\n"
                    + "float y(ivec2 p) { return dot(texelFetch(src, clamp(p, ivec2(0), srcSize - 1), 0).rgb, vec3(0.2126, 0.7152, 0.0722)); }\n"
                    + "void main() { ivec2 p = ivec2(gl_FragCoord.xy) * 2;"
                    + " o = vec4((y(p) + y(p + ivec2(1, 0)) + y(p + ivec2(0, 1)) + y(p + ivec2(1, 1))) * 0.25, 0.0, 0.0, 1.0); }\n";
    private static final String FS_FLOW =
            "#version 150\n"
                    + "uniform sampler2D cur; uniform sampler2D prv; uniform sampler2D coarse; uniform int lvl; uniform int top; uniform int radius;"
                    + " uniform ivec2 lsize; out vec4 o;\n"
                    + "float L(sampler2D t, ivec2 p) { return texelFetch(t, clamp(p, ivec2(0), lsize - 1), lvl).r; }\n"
                    + "float sad(ivec2 b, ivec2 off) { float s = 0.0;"
                    + " for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) s += abs(L(cur, b + ivec2(x, y)) - L(prv, b + ivec2(x, y) + off));"
                    + " return s; }\n"
                    + "void main() {\n"
                    + "  ivec2 bi = ivec2(gl_FragCoord.xy); ivec2 b = bi * 8; ivec2 init = ivec2(0);\n"
                    + "  if (top == 0) {\n"
                    + "    ivec2 c = bi / 2; ivec2 d = ivec2((bi.x & 1) * 2 - 1, (bi.y & 1) * 2 - 1); float bs = 1e9;\n"
                    + "    for (int k = 0; k < 4; k++) { ivec2 q = c + ivec2((k & 1) * d.x, (k >> 1) * d.y);"
                    + " ivec2 v = ivec2(texelFetch(coarse, max(q, ivec2(0)), 0).xy) * 2; float s0 = sad(b, v); if (s0 < bs) { bs = s0; init = v; } }\n"
                    + "  }\n"
                    + "  float best = 1e9; ivec2 bo = init;\n"
                    + "  for (int y = -radius; y <= radius; y++) for (int x = -radius; x <= radius; x++) {"
                    + " ivec2 v = init + ivec2(x, y); float s0 = sad(b, v); if (s0 < best) { best = s0; bo = v; } }\n"
                    + "  float zero = sad(b, ivec2(0));\n"
                    + "  if (lvl == 0 && zero <= best * 1.02) bo = ivec2(0);\n"
                    + "  o = vec4(vec2(bo), best, zero);\n"
                    + "}\n";
    private static final String FS_MEDIAN =
            "#version 150\n"
                    + "uniform sampler2D f; uniform ivec2 fsize; out vec4 o;\n"
                    + "void main() { ivec2 p = ivec2(gl_FragCoord.xy); vec2 v[9]; int n = 0;\n"
                    + "  for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) { v[n] = texelFetch(f, clamp(p + ivec2(x, y), ivec2(0), fsize - 1), 0).xy; n++; }\n"
                    + "  int bi = 0; float bs = 1e30;\n"
                    + "  for (int i = 0; i < 9; i++) { float t = 0.0; for (int j = 0; j < 9; j++) { vec2 d = v[i] - v[j]; t += dot(d, d); }"
                    + " if (t < bs) { bs = t; bi = i; } }\n"
                    + "  o = vec4(v[bi], 0.0, 1.0); }\n";

    private static boolean flowWanted(Slot p, Slot c) {
        if (flowBroken
                || !meshOk
                || !p.worldValid
                || !c.worldValid
                || !p.depthValid
                || !p.mats
                || !c.mats
                || p.bw != c.bw
                || p.bh != c.bh) {
            return false;
        }
        final double period =
                Vblank.ready() && Vblank.period() > 0.0 ? Vblank.period() : 1.0e9 / 60.0;
        final long gap = c.tf - p.tf;
        return gap > period * 1.2 && gap < 250_000_000L;
    }

    private static int texF(int fmt, int w, int h, int levels) throws Throwable {
        final int t = (int) GL45C.glCreateTextures(GL_TEXTURE_2D);
        GL45C.glTextureStorage2D(t, levels, fmt, w, h);
        GL45C.glTextureParameteri(t, GL_TEXTURE_MIN_FILTER, levels > 1 ? 9984 : GL_NEAREST);
        GL45C.glTextureParameteri(t, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        return t;
    }

    private static int fboOf(int tex, int level) throws Throwable {
        final int f = (int) GL45C.glCreateFramebuffers();
        GL45C.glNamedFramebufferTexture(f, GL_COLOR_ATTACHMENT0, tex, level);
        return f;
    }

    private static void flowSetup(int bw, int bh) throws Throwable {
        if (progLuma == 0) {
            progLuma = program(VS, FS_LUMA);
            GL20C.glUseProgram(progLuma);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progLuma, (CharSequence) "src"), 1);
            uLuSize = (int) GL20C.glGetUniformLocation(progLuma, (CharSequence) "srcSize");
            progFlow = program(VS, FS_FLOW);
            GL20C.glUseProgram(progFlow);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "cur"), 1);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "prv"), 2);
            GL20C.glUniform1i(
                    (int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "coarse"), 3);
            uFlLvl = (int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "lvl");
            uFlTop = (int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "top");
            uFlRad = (int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "radius");
            uFlSize = (int) GL20C.glGetUniformLocation(progFlow, (CharSequence) "lsize");
            progMedian = program(VS, FS_MEDIAN);
            GL20C.glUseProgram(progMedian);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progMedian, (CharSequence) "f"), 1);
            uMdSize = (int) GL20C.glGetUniformLocation(progMedian, (CharSequence) "fsize");
            GL20C.glUseProgram(0);
        }
        if (pwW == bw && pwH == bh && pwFbo != 0) {
            return;
        }
        pwW = bw;
        pwH = bh;
        pwTex = texF(GL_RGBA8, bw, bh, 1);
        pwDepth = (int) GL45C.glCreateRenderbuffers();
        GL45C.glNamedRenderbufferStorage(pwDepth, GL_DEPTH_COMPONENT24, bw, bh);
        pwFbo = fboOf(pwTex, 0);
        GL45C.glNamedFramebufferRenderbuffer(pwFbo, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, pwDepth);
        lumaW = (bw + 1) / 2;
        lumaH = (bh + 1) / 2;
        lumaA = texF(0x822E, lumaW, lumaH, FLOW_LEVELS);
        lumaB = texF(0x822E, lumaW, lumaH, FLOW_LEVELS);
        lumaFboA = fboOf(lumaA, 0);
        lumaFboB = fboOf(lumaB, 0);
        for (int l = 0; l < FLOW_LEVELS; l++) {
            flowW[l] = Math.max(1, ((lumaW >> l) + 7) / 8);
            flowH[l] = Math.max(1, ((lumaH >> l) + 7) / 8);
            flowTex[l] = texF(0x8814, flowW[l], flowH[l], 1);
            flowFbo[l] = fboOf(flowTex[l], 0);
        }
        flowFinal = texF(0x8814, flowW[0], flowH[0], 1);
        flowFinalFbo = fboOf(flowFinal, 0);
    }

    private static void computeFlow(Slot p, Slot c) {
        try {
            flowSetup(c.bw, c.bh);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, pwFbo);
            GL11C.glViewport(0, 0, c.bw, c.bh);
            depthMask.invoke(true);
            clear.invoke(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            if (!moveFrame(p, c)) {
                flowFor = null;
                return;
            }
            GL11C.glDisable(GL_DEPTH_TEST);
            GL11C.glDisable(GL_BLEND);
            GL30C.glBindVertexArray(vao);
            GL20C.glUseProgram(progLuma);
            GL20C.glUniform2i(uLuSize, c.bw, c.bh);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, lumaFboA);
            GL11C.glViewport(0, 0, lumaW, lumaH);
            bindUnit(1, pwTex);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, lumaFboB);
            bindUnit(1, c.worldTex);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL45C.glGenerateTextureMipmap(lumaA);
            GL45C.glGenerateTextureMipmap(lumaB);
            GL20C.glUseProgram(progFlow);
            bindUnit(1, lumaB);
            bindUnit(2, lumaA);
            for (int l = FLOW_LEVELS - 1; l >= 0; l--) {
                GL30C.glBindFramebuffer(GL_FRAMEBUFFER, flowFbo[l]);
                GL11C.glViewport(0, 0, flowW[l], flowH[l]);
                GL20C.glUniform1i(uFlLvl, l);
                GL20C.glUniform1i(uFlTop, l == FLOW_LEVELS - 1 ? 1 : 0);
                GL20C.glUniform1i(uFlRad, l == FLOW_LEVELS - 1 ? 6 : 2);
                GL20C.glUniform2i(uFlSize, Math.max(1, lumaW >> l), Math.max(1, lumaH >> l));
                bindUnit(3, l == FLOW_LEVELS - 1 ? flowTex[l] : flowTex[l + 1]);
                GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            }
            GL20C.glUseProgram(progMedian);
            GL20C.glUniform2i(uMdSize, flowW[0], flowH[0]);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, flowFinalFbo);
            GL11C.glViewport(0, 0, flowW[0], flowH[0]);
            bindUnit(1, flowTex[0]);
            GL11C.glDrawArrays(GL_TRIANGLES, 0, 3);
            GL13C.glActiveTexture(GL_TEXTURE0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, 0);
            flowDt = (c.tf - p.tf) / 1.0e9;
            flowFor = c;
        } catch (Throwable t) {
            flowBroken = true;
            flowFor = null;
            Apex.LOG.warn("Hitchless: optical flow off after an error", t);
            resetGl();
        }
    }

    private static boolean moveFrame(Slot p, Slot c) throws Throwable {
        final double[] m =
                mul(
                        mul(rx(Math.toRadians(p.pitch)), ry(Math.toRadians(p.yaw - c.yaw))),
                        rx(Math.toRadians(-c.pitch)));
        final double[] rd = rot4(m);
        final double[] mv = toD(p.mv), pj = toD(p.pj);
        final double[] ivp = inv4(mul4(pj, mv));
        if (ivp == null) {
            return false;
        }
        for (int i = 0; i < p.entCount; i++) {
            final int j = i * 3;
            entMove[j] = entMove[j + 1] = entMove[j + 2] = 0.0F;
            entRot[j] = entRot[j + 1] = 0.0F;
            entRot[j + 2] = p.entNeck[i];
            final Object ref = p.entRef[i];
            if (ref == null) {
                continue;
            }
            for (int q = 0; q < c.entCount; q++) {
                if (c.entRef[q] == ref) {
                    entMove[j] = (float) (c.entPos[q * 3] - p.entPos[j]);
                    entMove[j + 1] = (float) (c.entPos[q * 3 + 1] - p.entPos[j + 1]);
                    entMove[j + 2] = (float) (c.entPos[q * 3 + 2] - p.entPos[j + 2]);
                    entRot[j] = (float) Math.toRadians(-wrapDeg(c.entYaw[q * 2] - p.entYaw[i * 2]));
                    entRot[j + 1] =
                            (float)
                                    Math.toRadians(
                                            -wrapDeg(c.entYaw[q * 2 + 1] - p.entYaw[i * 2 + 1]));
                    break;
                }
            }
        }
        GL11C.glEnable(GL_DEPTH_TEST);
        GL11C.glDepthFunc(GL_LESS);
        GL11C.glDisable(GL_BLEND);
        GL11C.glDisable(GL_CULL_FACE);
        bindUnit(1, p.worldTex);
        bindUnit(3, p.depthTex);
        GL20C.glUseProgram(progMesh);
        GL20C.glUniformMatrix4fv(uMIvp, false, toF(ivp));
        GL20C.glUniformMatrix4fv(uMW, false, toF(mul4(pj, mul4(rd, mv))));
        GL20C.glUniform3f(
                uMDelta,
                (float) (c.camX - p.camX),
                (float) (c.camY - p.camY),
                (float) (c.camZ - p.camZ));
        GL20C.glUniformMatrix4fv(uMMv0, false, p.mv);
        final int step = Math.max(2, Math.round(p.h / 540.0F));
        final int vw = p.vrect[2] - p.vrect[0], vh = p.vrect[3] - p.vrect[1];
        final int gw = (vw + step - 1) / step, gh = (vh + step - 1) / step;
        GL20C.glUniform1i(uMGridW, gw);
        GL20C.glUniform1f(uMStep, (float) step);
        GL20C.glUniform2f(uMSize, (float) p.bw, (float) p.bh);
        uniform4f(uMVrect, p.vrect[0], p.vrect[1], p.vrect[2], p.vrect[3]);
        GL20C.glUniform1f(uMTSec, 1.0F);
        GL20C.glUniform1i(uMEntCount, p.entCount);
        if (p.entCount > 0 && uMEntMin >= 0) {
            GL20C.glUniform3fv(uMEntMin, p.entMin);
            GL20C.glUniform3fv(uMEntMax, p.entMax);
            GL20C.glUniform3fv(uMEntVel, entMove);
            if (uMEntCtr >= 0) {
                GL20C.glUniform3fv(uMEntCtr, p.entCtr);
                GL20C.glUniform3fv(uMEntRot, entRot);
            }
        }
        GL20C.glUniform1i(uMUseFlow, 0);
        GL20C.glUniform1f(uMDilate, (float) (step * 4));
        GL30C.glBindVertexArray(vao);
        GL20C.glUniform1i(uMLayer, 1);
        GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
        GL20C.glUniform1i(uMLayer, 0);
        GL11C.glDrawArrays(GL_TRIANGLES, 0, gw * gh * 6);
        return true;
    }

    private static volatile boolean layerPass;
    private static int lyBound, lyN;
    private static Slot lySlot;
    private static final float[] lyPart = new float[LAYER_MAX];
    private static boolean lyBroken;
    private static long lastPresentAt;
    private static double gameGapNs = 16_000_000.0;
    private static volatile long drawDue;
    private static MethodHandle clearNamedFb;
    private static final java.nio.FloatBuffer ZERO4 =
            java.nio.ByteBuffer.allocateDirect(16)
                    .order(java.nio.ByteOrder.nativeOrder())
                    .asFloatBuffer();

    public static boolean layerPass() {
        return layerPass;
    }

    static int layerFbo() {
        return lyBound;
    }

    public static float layerPartial(int j) {
        return lyPart[j];
    }

    public static int planLayers(float partial) {
        lyN = 0;
        lySlot = null;
        if (((!active || !bound || lyBroken) || !ApexConfig.hitchlessFrameGen)
                || terrainTest != 1
                || depthFmt == 0
                || depthBroken
                || !dev.apex.mc.FramePasses.worldActive()
                || !Vblank.ready()
                || Vblank.period() <= 0.0) {
            return 0;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final net.minecraft.entity.Entity e = mc.getCamera();
            final TickSnap ts = tickSnap;
            if (mc.world == null
                    || e == null
                    || ts == null
                    || ts.cam != e
                    || System.nanoTime() - ts.at > 200_000_000L
                    || Math.abs(ts.partial - partial) > 1.0e-4F) {
                return 0;
            }
            final double per = Vblank.period();
            int k = Math.min(LAYER_MAX, (int) Math.ceil(gameGapNs / per - 0.05) - 1);
            if (k <= 0) {
                return 0;
            }
            final Slot s = drawSlot();
            if (s == null
                    || dev.apex.mc.FramePasses.worldWidth() != s.bw
                    || dev.apex.mc.FramePasses.worldHeight() != s.bh) {
                return 0;
            }
            int n = 0;
            for (int j = 1; j <= k; j++) {
                final double p = ts.partial + j * per * 20.0e-9;
                if (p > 2.0) {
                    break;
                }
                if (s.lyFbo[n] == 0) {
                    s.lyColor[n] = newTex(GL_RGBA8, s.bw, s.bh);
                    s.lyDepth[n] = newTex(depthFmt, s.bw, s.bh);
                    GL45C.glTextureParameteri(s.lyDepth[n], GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                    GL45C.glTextureParameteri(s.lyDepth[n], GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                    s.lyFbo[n] = fboOf(s.lyColor[n], 0);
                    GL45C.glNamedFramebufferTexture(s.lyFbo[n], depthAttach, s.lyDepth[n], 0);
                    if (clearNamedFb == null) {
                        clearNamedFb =
                                h(
                                        "GL45C",
                                        "glClearNamedFramebufferfv",
                                        void.class,
                                        int.class,
                                        int.class,
                                        int.class,
                                        java.nio.FloatBuffer.class);
                    }
                }
                s.lyAt[n] = ts.at + Math.round(j * per);
                lyPart[n] = (float) p;
                s.lyCam[n * 3] = e.prevTickX + (e.x - e.prevTickX) * p;
                s.lyCam[n * 3 + 1] = e.prevTickY + (e.y - e.prevTickY) * p;
                s.lyCam[n * 3 + 2] = e.prevTickZ + (e.z - e.prevTickZ) * p;
                n++;
            }
            lySlot = n > 0 ? s : null;
            lyN = n;
            return n;
        } catch (Throwable t) {
            lyBroken = true;
            Apex.LOG.warn("Hitchless: exact layers off after an error", t);
            return 0;
        }
    }

    public static boolean beginLayer(int j, boolean clear) {
        final Slot s = lySlot;
        if (s == null || j >= lyN || lyBroken || !dev.apex.mc.FramePasses.worldActive()) {
            return false;
        }
        try {
            if (clear) {
                blit.invoke(
                        dev.apex.mc.FramePasses.worldFbo(),
                        s.lyFbo[j],
                        0,
                        0,
                        s.bw,
                        s.bh,
                        0,
                        0,
                        s.bw,
                        s.bh,
                        GL_DEPTH_BUFFER_BIT,
                        GL_NEAREST);
                clearNamedFb.invoke(s.lyFbo[j], 0x1800, 0, ZERO4);
            }
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, s.lyFbo[j]);
            lyBound = s.lyFbo[j];
            layerPass = true;
            return true;
        } catch (Throwable t) {
            lyBroken = true;
            lyN = 0;
            Apex.LOG.warn("Hitchless: exact layers off after an error", t);
            return false;
        }
    }

    public static void endLayer() {
        layerPass = false;
        lyBound = 0;
        try {
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, dev.apex.mc.FramePasses.worldFbo());
        } catch (Throwable t) {
            lyBroken = true;
        }
    }

    private static boolean partsTouched;
    private static int uLHandLOn = -1, handLayNow = -1;
    private static int uLHandOn = -1,
            uLHandShift = -1,
            uLChatRect = -1,
            uLChatShift = -1,
            uLErase0 = -1,
            uLErase1 = -1,
            uLCenter = -1,
            uLKeepR = -1;
    private static float handSX, handSY;
    private static boolean handNow;
    private static final boolean[] chestMoved = new boolean[ENT_MAX];

    private static void hudUniforms(Slot s, boolean on) throws Throwable {
        if (uLHandOn < 0) {
            return;
        }
        final boolean lay = on && s.handValid && handLayNow >= 0 && handLayNow < s.handLayN;
        GL20C.glUniform1i(uLHandLOn, lay ? 1 : 0);
        GL20C.glUniform1i(uLHandOn, on && !lay && handNow && s.handValid ? 1 : 0);
        GL20C.glUniform2f(uLHandShift, handSX, handSY);
        GL20C.glUniform1f(uLChatShift, on ? HitchWorld.chatShift : 0.0F);
        uniform4f(
                uLChatRect,
                HitchWorld.chatRect[0],
                HitchWorld.chatRect[1],
                HitchWorld.chatRect[2],
                HitchWorld.chatRect[3]);
        final float[] e0 = on ? HitchWorld.erase0 : new float[4],
                e1 = on ? HitchWorld.erase1 : new float[4];
        uniform4f(uLErase0, e0[0], e0[1], e0[2], e0[3]);
        uniform4f(uLErase1, e1[0], e1[1], e1[2], e1[3]);
        GL20C.glUniform2f(uLCenter, s.w / 2.0F, s.h / 2.0F);
        GL20C.glUniform1f(uLKeepR, HitchWorld.keepR);
    }

    private static double[] bob(Slot s, double P) {
        final double pin = Math.min(P, 1.0);
        double walk = s.bobWalkPrev + (s.bobWalk - s.bobWalkPrev) * pin;
        if (P > 1.0) {
            walk += Math.hypot(s.vx, s.vz) / 20.0 * 0.6 * (P - 1.0);
        }
        final double amt = s.bobAmtPrev + (s.bobAmt - s.bobAmtPrev) * pin;
        final double f = -walk;
        return new double[] {
            Math.sin(f * Math.PI) * amt * 0.5, -Math.abs(Math.cos(f * Math.PI) * amt)
        };
    }

    private static boolean rainLayerOk(Slot s, long nowC) {
        if (s.lyCount == 0) {
            return true;
        }
        final double per = Vblank.ready() && Vblank.period() > 0.0 ? Vblank.period() : 1.0e9 / 60.0;
        return nowC - s.tf > (s.lyCount + 0.3) * per;
    }

    private static long fireUvAt;

    static HitchShadow.Parts shadowParts() {
        if ((!active) || RING[0] == null) {
            return null;
        }
        final Slot s = drawSlot();
        if (s == null) {
            return null;
        }
        partsTouched = true;
        return s.parts;
    }

    private static final boolean[] shDrawn = new boolean[ENT_MAX], shGone = new boolean[ENT_MAX];
    private static final double[] shPos = new double[ENT_MAX * 3], shSpeed = new double[ENT_MAX];
    private static final float[] shBody = new float[ENT_MAX],
            shHead = new float[ENT_MAX],
            shMin = new float[ENT_MAX * 3];

    private static int shadowEntities(
            Slot s, double[] rdmv, double cx, double cy, double cz, long nowC, double viewYaw) {
        final double ticks = Math.max(0.0, (nowC - s.tf) * 20.0e-9);
        java.util.Arrays.fill(shDrawn, false);
        for (int i = 0; i < s.entCount; i++) {
            final int j = i * 3;
            shPos[j] = s.entPos[j] + entMove[j];
            shPos[j + 1] = s.entPos[j + 1] + entMove[j + 1];
            shPos[j + 2] = s.entPos[j + 2] + entMove[j + 2];
            shBody[i] = (float) (s.entYaw[i * 2] - Math.toDegrees(entRot[j]));
            shHead[i] = (float) (s.entYaw[i * 2 + 1] - Math.toDegrees(entRot[j + 1]));
            shSpeed[i] =
                    ticks >= 0.5
                            ? Math.hypot(entMove[j], entMove[j + 2]) / ticks
                            : Math.hypot(s.entVel[j], s.entVel[j + 2]) / 20.0;
        }
        final int drew =
                HitchShadow.drawEntities(
                        s.shadow,
                        s.entCount,
                        rdmv,
                        s.pj,
                        cx,
                        cy,
                        cz,
                        shPos,
                        shBody,
                        shHead,
                        shSpeed,
                        ticks,
                        s.lightTex,
                        s.fog,
                        shDrawn,
                        viewYaw,
                        s.atlasTex,
                        nowC,
                        shGone);
        ReplayGame.publish(s.entRef, s.shadow, shDrawn, s.entCount, s.skippedIds);
        return drew;
    }

    private static Slot rainSlot;
    private static boolean rainDone;

    public static boolean beginRain() {
        if ((!active || lyBroken || !dev.apex.mc.FramePasses.worldActive())
                || terrainTest != 1
                || depthFmt == 0
                || depthBroken) {
            return false;
        }
        try {
            final Slot s = drawSlot();
            if (s == null
                    || dev.apex.mc.FramePasses.worldWidth() != s.bw
                    || dev.apex.mc.FramePasses.worldHeight() != s.bh) {
                return false;
            }
            if (s.rainFbo == 0) {
                s.rainColor = newTex(GL_RGBA8, s.bw, s.bh);
                s.rainDepth = newTex(depthFmt, s.bw, s.bh);
                s.rainFbo = fboOf(s.rainColor, 0);
                GL45C.glNamedFramebufferTexture(s.rainFbo, depthAttach, s.rainDepth, 0);
                if (clearNamedFb == null) {
                    clearNamedFb =
                            h(
                                    "GL45C",
                                    "glClearNamedFramebufferfv",
                                    void.class,
                                    int.class,
                                    int.class,
                                    int.class,
                                    java.nio.FloatBuffer.class);
                }
            }
            blit.invoke(
                    dev.apex.mc.FramePasses.worldFbo(),
                    s.rainFbo,
                    0,
                    0,
                    s.bw,
                    s.bh,
                    0,
                    0,
                    s.bw,
                    s.bh,
                    GL_DEPTH_BUFFER_BIT,
                    GL_NEAREST);
            clearNamedFb.invoke(s.rainFbo, 0x1800, 0, ZERO4);
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, s.rainFbo);
            lyBound = s.rainFbo;
            layerPass = true;
            rainSlot = s;
            return true;
        } catch (Throwable t) {
            lyBroken = true;
            Apex.LOG.warn("Hitchless: the rain layer is off after an error", t);
            return false;
        }
    }

    public static void endRain() {
        rainDone = rainSlot != null;
        endLayer();
    }

    private static Slot handLaySlot;
    private static int handLayDone, handLayPrev;
    private static final java.nio.FloatBuffer ONE1 =
            java.nio.ByteBuffer.allocateDirect(4)
                    .order(java.nio.ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .put(0, 1.0F);

    public static boolean beginHandLayer(int j) {
        final Slot s = lySlot;
        if (s == null || j >= lyN || lyBroken) {
            return false;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final RenderTarget rt = mc.getRenderTarget();
            if (rt.width != s.w || rt.height != s.h) {
                return false;
            }
            if (s.handLayDepth == 0) {
                s.handLayDepth = (int) GL45C.glCreateRenderbuffers();
                GL45C.glNamedRenderbufferStorage(s.handLayDepth, GL_DEPTH_COMPONENT24, s.w, s.h);
            }
            if (s.handLayFbo[j] == 0) {
                s.handLay[j] = newTex(GL_RGBA8, s.w, s.h);
                s.handLayFbo[j] = fboOf(s.handLay[j], 0);
                GL45C.glNamedFramebufferRenderbuffer(
                        s.handLayFbo[j], GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, s.handLayDepth);
                if (clearNamedFb == null) {
                    clearNamedFb =
                            h(
                                    "GL45C",
                                    "glClearNamedFramebufferfv",
                                    void.class,
                                    int.class,
                                    int.class,
                                    int.class,
                                    java.nio.FloatBuffer.class);
                }
            }
            clearNamedFb.invoke(s.handLayFbo[j], 0x1800, 0, ZERO4);
            clearNamedFb.invoke(s.handLayFbo[j], 0x1801, 0, ONE1);
            handLayPrev = rt.frameBufferId;
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, s.handLayFbo[j]);
            layerPass = true;
            handLaySlot = s;
            return true;
        } catch (Throwable t) {
            lyBroken = true;
            Apex.LOG.warn("Hitchless: hand layers off after an error", t);
            return false;
        }
    }

    public static void endHandLayer(int j) {
        layerPass = false;
        handLayDone = Math.max(handLayDone, j + 1);
        try {
            GL30C.glBindFramebuffer(GL_FRAMEBUFFER, handLayPrev);
        } catch (Throwable t) {
            lyBroken = true;
        }
    }

    public static int layerCount() {
        return lySlot == null ? 0 : lyN;
    }

    private static boolean inRing(Slot s) {
        for (Slot r : RING) {
            if (r == s) {
                return true;
            }
        }
        return false;
    }

    private static int drawChecks;
    private static long hitchSerial;

    private static double[] toD(float[] a) {
        final double[] r = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            r[i] = a[i];
        }
        return r;
    }

    private static float[] toF(double[] a) {
        final float[] r = new float[a.length];
        for (int i = 0; i < a.length; i++) {
            r[i] = (float) a[i];
        }
        return r;
    }

    static double[] mul4(double[] a, double[] b) {
        final double[] r = new double[16];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                double v = 0.0;
                for (int k = 0; k < 4; k++) {
                    v += a[k * 4 + row] * b[c * 4 + k];
                }
                r[c * 4 + row] = v;
            }
        }
        return r;
    }

    static double[] inv4(double[] m) {
        final double[] inv = new double[16];
        inv[0] =
                m[5] * m[10] * m[15]
                        - m[5] * m[11] * m[14]
                        - m[9] * m[6] * m[15]
                        + m[9] * m[7] * m[14]
                        + m[13] * m[6] * m[11]
                        - m[13] * m[7] * m[10];
        inv[4] =
                -m[4] * m[10] * m[15]
                        + m[4] * m[11] * m[14]
                        + m[8] * m[6] * m[15]
                        - m[8] * m[7] * m[14]
                        - m[12] * m[6] * m[11]
                        + m[12] * m[7] * m[10];
        inv[8] =
                m[4] * m[9] * m[15]
                        - m[4] * m[11] * m[13]
                        - m[8] * m[5] * m[15]
                        + m[8] * m[7] * m[13]
                        + m[12] * m[5] * m[11]
                        - m[12] * m[7] * m[9];
        inv[12] =
                -m[4] * m[9] * m[14]
                        + m[4] * m[10] * m[13]
                        + m[8] * m[5] * m[14]
                        - m[8] * m[6] * m[13]
                        - m[12] * m[5] * m[10]
                        + m[12] * m[6] * m[9];
        inv[1] =
                -m[1] * m[10] * m[15]
                        + m[1] * m[11] * m[14]
                        + m[9] * m[2] * m[15]
                        - m[9] * m[3] * m[14]
                        - m[13] * m[2] * m[11]
                        + m[13] * m[3] * m[10];
        inv[5] =
                m[0] * m[10] * m[15]
                        - m[0] * m[11] * m[14]
                        - m[8] * m[2] * m[15]
                        + m[8] * m[3] * m[14]
                        + m[12] * m[2] * m[11]
                        - m[12] * m[3] * m[10];
        inv[9] =
                -m[0] * m[9] * m[15]
                        + m[0] * m[11] * m[13]
                        + m[8] * m[1] * m[15]
                        - m[8] * m[3] * m[13]
                        - m[12] * m[1] * m[11]
                        + m[12] * m[3] * m[9];
        inv[13] =
                m[0] * m[9] * m[14]
                        - m[0] * m[10] * m[13]
                        - m[8] * m[1] * m[14]
                        + m[8] * m[2] * m[13]
                        + m[12] * m[1] * m[10]
                        - m[12] * m[2] * m[9];
        inv[2] =
                m[1] * m[6] * m[15]
                        - m[1] * m[7] * m[14]
                        - m[5] * m[2] * m[15]
                        + m[5] * m[3] * m[14]
                        + m[13] * m[2] * m[7]
                        - m[13] * m[3] * m[6];
        inv[6] =
                -m[0] * m[6] * m[15]
                        + m[0] * m[7] * m[14]
                        + m[4] * m[2] * m[15]
                        - m[4] * m[3] * m[14]
                        - m[12] * m[2] * m[7]
                        + m[12] * m[3] * m[6];
        inv[10] =
                m[0] * m[5] * m[15]
                        - m[0] * m[7] * m[13]
                        - m[4] * m[1] * m[15]
                        + m[4] * m[3] * m[13]
                        + m[12] * m[1] * m[7]
                        - m[12] * m[3] * m[5];
        inv[14] =
                -m[0] * m[5] * m[14]
                        + m[0] * m[6] * m[13]
                        + m[4] * m[1] * m[14]
                        - m[4] * m[2] * m[13]
                        - m[12] * m[1] * m[6]
                        + m[12] * m[2] * m[5];
        inv[3] =
                -m[1] * m[6] * m[11]
                        + m[1] * m[7] * m[10]
                        + m[5] * m[2] * m[11]
                        - m[5] * m[3] * m[10]
                        - m[9] * m[2] * m[7]
                        + m[9] * m[3] * m[6];
        inv[7] =
                m[0] * m[6] * m[11]
                        - m[0] * m[7] * m[10]
                        - m[4] * m[2] * m[11]
                        + m[4] * m[3] * m[10]
                        + m[8] * m[2] * m[7]
                        - m[8] * m[3] * m[6];
        inv[11] =
                -m[0] * m[5] * m[11]
                        + m[0] * m[7] * m[9]
                        + m[4] * m[1] * m[11]
                        - m[4] * m[3] * m[9]
                        - m[8] * m[1] * m[7]
                        + m[8] * m[3] * m[5];
        inv[15] =
                m[0] * m[5] * m[10]
                        - m[0] * m[6] * m[9]
                        - m[4] * m[1] * m[10]
                        + m[4] * m[2] * m[9]
                        + m[8] * m[1] * m[6]
                        - m[8] * m[2] * m[5];
        final double det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12];
        if (Math.abs(det) < 1.0e-30) {
            return null;
        }
        for (int i = 0; i < 16; i++) {
            inv[i] /= det;
        }
        return inv;
    }

    private static double[] rot4(double[] m) {
        final double[] rd = new double[16];
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                rd[c * 4 + r] = m[c * 3 + r];
            }
        }
        rd[15] = 1.0;
        return rd;
    }

    private static double[] rx(double a) {
        final double c = Math.cos(a), s = Math.sin(a);
        return new double[] {1, 0, 0, 0, c, -s, 0, s, c};
    }

    private static double[] ry(double a) {
        final double c = Math.cos(a), s = Math.sin(a);
        return new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
    }

    private static double[] mul(double[] a, double[] b) {
        final double[] r = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return r;
    }
}
