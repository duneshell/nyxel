package dev.apex.misc;

import dev.apex.Apex;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ScanOut {
    private ScanOut() {}

    static volatile int state;
    private static boolean shown, chaseOk, calibrated;
    private static int w, h, cur = -1;
    private static long nextCheckAt, leftUntil;
    private static final Object I = Native.INT, L = Native.LONG;
    private static final int SCR_SIZE = 1 << 18;
    private static long scr;
    private static ByteBuffer sb;
    private static int sp;

    private static void reset() {
        sp = 0;
    }

    private static long al(int bytes) {
        sp = (sp + 15) & ~15;
        if (sp + bytes > SCR_SIZE) {
            throw new IllegalStateException("scratch");
        }
        final long a = scr + sp;
        for (int i = sp; i < sp + bytes; i++) {
            sb.put(i, (byte) 0);
        }
        sp += bytes;
        return a;
    }

    private static int o(long a) {
        return (int) (a - scr);
    }

    private static void pI(long a, int v) {
        sb.putInt(o(a), v);
    }

    private static void pL(long a, long v) {
        sb.putLong(o(a), v);
    }

    private static void pF(long a, float v) {
        sb.putFloat(o(a), v);
    }

    private static int gI(long a) {
        return sb.getInt(o(a));
    }

    private static long gL(long a) {
        return sb.getLong(o(a));
    }

    private static long str(String s) {
        final byte[] b = (s + "\0").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        final long a = al(b.length);
        for (int i = 0; i < b.length; i++) {
            sb.put(o(a) + i, b[i]);
        }
        return a;
    }

    private static String cstr(long a, int max) {
        final StringBuilder r = new StringBuilder();
        for (int i = 0; i < max; i++) {
            final byte c = sb.get(o(a) + i);
            if (c == 0) {
                break;
            }
            r.append((char) c);
        }
        return r.toString();
    }

    private static MethodHandle vk(String name, Object ret, Object... args) {
        final MethodHandle m = Native.fn("libvulkan.so.1", name, ret, args);
        if (m == null) {
            throw new IllegalStateException("Vulkan has no " + name);
        }
        return m;
    }

    private static void ok(int r, String what) {
        if (r < 0) {
            throw new IllegalStateException(what + " failed (VkResult " + r + ")");
        }
    }

    private static MethodHandle createInstance,
            enumPhys,
            physProps2,
            queueFamProps,
            memProps,
            formatProps,
            physFeatures2,
            enumDevExt,
            createDevice,
            getQueue,
            createXlibSurface,
            surfSupport,
            surfCaps,
            surfFormats,
            surfModes,
            createSwapchain,
            swapImages,
            acquire,
            queuePresent,
            createView,
            createBuffer,
            bufReq,
            allocMem,
            bindBufMem,
            mapMem,
            getMemFd,
            createShader,
            createDsl,
            createPl,
            createCompute,
            createPool,
            allocSets,
            updateSets,
            createCmdPool,
            allocCmd,
            beginCmd,
            endCmd,
            resetCmd,
            cmdBindPipe,
            cmdBindSets,
            cmdPush,
            cmdDispatch,
            cmdBarrier,
            cmdCopyBufImg,
            queueSubmit,
            createFence,
            waitFences,
            resetFences,
            getDevProc;
    private static long inst,
            phys,
            dev,
            qComp,
            qPres,
            surface,
            swapchain,
            pipe,
            plLayout,
            dsPool,
            cmdPool;
    private static int famGfx, famComp, famPres, nImg;
    private static long[] images, views, sets;
    private static long picBuf, picMem, hostBuf, hostMem;
    private static ByteBuffer H;
    private static long picSize;
    private static int slotW, capA, stagingOff;

    private static final int RING = 16;
    private static final long[] ringCb = new long[RING], ringFence = new long[RING];
    private static int ringAt;
    private static long chaseCb[] = new long[0], chaseFence;
    private static int chaseBands = -1, chaseImg = -1, chaseGroups;
    private static boolean chaseInFlight;

    private static MethodHandle glCreateMem,
            glMemParam,
            glImportFd,
            glBufStorageMem,
            glGetUuid,
            glCreateBuffers,
            glGetTexSub,
            glBindBuffer,
            glGetError,
            glFence,
            glWait,
            glDelSync,
            glFlush;
    private static int glBuf, glMem;
    private static MethodHandle xOpen,
            xCreate,
            xMap,
            xUnmap,
            xSync,
            xBackNone,
            xGetXcb,
            xcbGenId,
            xcbRegister,
            xcbSelect,
            xcbPoll,
            xcbFlush,
            cFree;
    private static long dpy, child, xcb, special;

    private static MethodHandle gl(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    static void init(long parent, int width, int height, int bw, int bh, int fullTex) {
        if (state != 0) {
            return;
        }
        state = -1;
        try {
            if (!Native.LINUX || System.getenv("DISPLAY") == null || !Native.ok() || parent == 0L) {
                throw new IllegalStateException("needs Linux with X11");
            }
            final Object seg = Native.alloc(SCR_SIZE);
            scr = Native.address(seg);
            sb = Native.buffer(seg);
            w = width;
            h = height;
            linkGl();
            linkX();
            linkVk();
            dpy = (long) xOpen.invoke(0L);
            if (dpy == 0L) {
                throw new IllegalStateException("no X11 connection");
            }
            child = (long) xCreate.invoke(dpy, parent, 0, 0, w, h, 0, 0L, 0L);
            xBackNone.invoke(dpy, child, 0L);
            xSync.invoke(dpy, 0);
            presentEvents();
            device();
            swapchain();
            buffers(bw, bh);
            importGl();
            commands();
            if (chaseOk) {
                pipeline();
            }
            semaphores();
            presentReady = true;
            if (!enter(fullTex, true)) {
                hide();
                state = -1;
                return;
            }
            hide();
            state = 1;
        } catch (Throwable t) {
            state = -1;
        }
    }

    static volatile boolean presentReady;
    private static boolean glSemOk, semExt;
    private static MethodHandle createSem, getSemFd, glGenSem, glImportSemFd, glSignalSem;
    private static final long[] acqSem = new long[RING],
            doneSem = new long[RING],
            glSemVk = new long[RING];
    private static final int[] glSem = new int[RING];
    private static final long[] stagingFence = new long[3];
    private static int stagingAt, presented, presentFails;

    private static void semaphores() throws Throwable {
        createSem = vk("vkCreateSemaphore", I, L, L, L, L);
        for (int i = 0; i < RING; i++) {
            reset();
            final long ci = al(24);
            pI(ci, 9);
            final long ps = al(8);
            ok((int) createSem.invoke(dev, ci, 0L, ps), "vkCreateSemaphore");
            acqSem[i] = gL(ps);
            ok((int) createSem.invoke(dev, ci, 0L, ps), "vkCreateSemaphore");
            doneSem[i] = gL(ps);
        }
        try {
            if (!semExt) {
                throw new IllegalStateException("no VK_KHR_external_semaphore_fd");
            }
            reset();
            getSemFd =
                    need(
                            Native.fnAt(
                                    (long) getDevProc.invoke(dev, str("vkGetSemaphoreFdKHR")),
                                    I,
                                    L,
                                    L,
                                    L),
                            "vkGetSemaphoreFdKHR");
            glGenSem = gl("EXTSemaphore", "glGenSemaphoresEXT", int.class);
            glImportSemFd =
                    gl(
                            "EXTSemaphoreFD",
                            "glImportSemaphoreFdEXT",
                            void.class,
                            int.class,
                            int.class,
                            int.class);
            glSignalSem =
                    gl(
                            "EXTSemaphore",
                            "glSignalSemaphoreEXT",
                            void.class,
                            int.class,
                            int[].class,
                            int[].class,
                            int[].class);
            glGetError.invoke();
            for (int i = 0; i < RING; i++) {
                reset();
                final long ex = al(24);
                pI(ex, 1000077000);
                pI(ex + 16, 1);
                final long ci = al(24);
                pI(ci, 9);
                pL(ci + 8, ex);
                final long ps = al(8);
                ok((int) createSem.invoke(dev, ci, 0L, ps), "vkCreateSemaphore (shared)");
                glSemVk[i] = gL(ps);
                final long gi = al(32);
                pI(gi, 1000079001);
                pL(gi + 16, glSemVk[i]);
                pI(gi + 24, 1);
                final long pfd = al(4);
                ok((int) getSemFd.invoke(dev, gi, pfd), "vkGetSemaphoreFdKHR");
                glSem[i] = (int) glGenSem.invoke();
                glImportSemFd.invoke(glSem[i], 0x9586, gI(pfd));
            }
            glSemOk = (int) glGetError.invoke() == 0;
        } catch (Throwable t) {
            glSemOk = false;
        }
    }

    static boolean present(int fullTex, int width, int height) {
        if (!presentReady || width != w || height != h) {
            return false;
        }
        try {
            if (!shown) {
                xMap.invoke(dpy, child);
                xSync.invoke(dpy, 0);
                shown = true;
            }
            final long cb = ringNext();
            final int slotI = ringUsed;
            reset();
            final long pIdx = al(4);
            final int ar =
                    (int) acquire.invoke(dev, swapchain, 20_000_000L, acqSem[slotI], 0L, pIdx);
            if (ar == -1000001004) {
                endCmd.invoke(cb);
                presentReady = false;
                hide();
                return false;
            }
            if (ar != 0 && ar != 1000001003) {
                endCmd.invoke(cb);
                submitEmpty(slotI);
                return false;
            }
            final int img = gI(pIdx);
            final int k = stagingAt;
            stagingAt = (stagingAt + 1) % 3;
            if (stagingFence[k] != 0L) {
                final long pf = al(8);
                pL(pf, stagingFence[k]);
                waitFences.invoke(dev, 1, pf, 1, 50_000_000L);
            }
            final long base = k == 0 ? stagingOff : (long) (k - 1) * slotW * 4L;
            glRead(fullTex, 0, 0, w, h, 0x80E1, base, w * h * 4);
            if (glSemOk) {
                glSignalSem.invoke(glSem[slotI], new int[] {glBuf}, new int[0], new int[0]);
                glFlush.invoke();
            } else {
                glDone();
            }
            reset();
            barrier(cb, img, 0, 1, 0, 4096, 1, 4096);
            copyRowsFrom(cb, img, 0, h, base);
            barrier(cb, img, 1, 1000001002, 4096, 0, 4096, 8192);
            endCmd.invoke(cb);
            final long pc = al(8);
            pL(pc, cb);
            final long waits = al(16);
            pL(waits, acqSem[slotI]);
            pL(waits + 8, glSemVk[slotI]);
            final long stages = al(8);
            pI(stages, 4096);
            pI(stages + 4, 4096);
            final long sig = al(8);
            pL(sig, doneSem[slotI]);
            final long si = al(72);
            pI(si, 4);
            pI(si + 16, glSemOk ? 2 : 1);
            pL(si + 24, waits);
            pL(si + 32, stages);
            pI(si + 40, 1);
            pL(si + 48, pc);
            pI(si + 56, 1);
            pL(si + 64, sig);
            ok((int) queueSubmit.invoke(qComp, 1, si, ringFence[slotI]), "vkQueueSubmit (present)");
            stagingFence[k] = ringFence[slotI];
            final long sw = al(8);
            pL(sw, swapchain);
            final long ix = al(4);
            pI(ix, img);
            final long pw = al(8);
            pL(pw, doneSem[slotI]);
            final long pi = al(64);
            pI(pi, 1000001001);
            pI(pi + 16, 1);
            pL(pi + 24, pw);
            pI(pi + 32, 1);
            pL(pi + 40, sw);
            pL(pi + 48, ix);
            final int pr = (int) queuePresent.invoke(qPres, pi);
            if (pr == -1000001004) {
                presentReady = false;
                hide();
                return false;
            }
            ok(pr, "vkQueuePresentKHR");
            if ((presented++ & 63) == 0) {
                xcbFlush.invoke(xcb);
                pollPresent();
            }
            return true;
        } catch (Throwable t) {
            if (++presentFails >= 3) {
                presentReady = false;
                hide();
                Apex.LOG.warn("Nyxel's Vulkan present failed; back to Zink's swap", t);
            }
            return false;
        }
    }

    private static void submitEmpty(int slotI) throws Throwable {
        reset();
        final long si = al(72);
        pI(si, 4);
        ok((int) queueSubmit.invoke(qComp, 1, si, ringFence[slotI]), "vkQueueSubmit (empty)");
    }

    static void hidePresent() {
        if (shown && state != 1) {
            hide();
        }
    }

    private static void linkGl() throws Exception {
        glCreateMem = gl("EXTMemoryObject", "glCreateMemoryObjectsEXT", int.class);
        glMemParam =
                gl(
                        "EXTMemoryObject",
                        "glMemoryObjectParameterivEXT",
                        void.class,
                        int.class,
                        int.class,
                        int[].class);
        glImportFd =
                gl(
                        "EXTMemoryObjectFD",
                        "glImportMemoryFdEXT",
                        void.class,
                        int.class,
                        long.class,
                        int.class,
                        int.class);
        glBufStorageMem =
                gl(
                        "EXTMemoryObject",
                        "glNamedBufferStorageMemEXT",
                        void.class,
                        int.class,
                        long.class,
                        int.class,
                        long.class);
        glGetUuid =
                gl(
                        "EXTMemoryObject",
                        "glGetUnsignedBytevEXT",
                        void.class,
                        int.class,
                        ByteBuffer.class);
        glCreateBuffers = gl("GL45C", "glCreateBuffers", int.class);
        glGetTexSub =
                gl(
                        "GL45C",
                        "glGetTextureSubImage",
                        void.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        long.class);
        glBindBuffer = gl("GL15C", "glBindBuffer", void.class, int.class, int.class);
        glGetError = gl("GL11C", "glGetError", int.class);
        glFence = gl("GL32C", "glFenceSync", long.class, int.class, int.class);
        glWait = gl("GL32C", "glClientWaitSync", int.class, long.class, int.class, long.class);
        glDelSync = gl("GL32C", "glDeleteSync", void.class, long.class);
        glFlush = gl("GL11C", "glFlush", void.class);
    }

    private static MethodHandle need(MethodHandle m, String what) {
        if (m == null) {
            throw new IllegalStateException("no " + what);
        }
        return m;
    }

    private static void linkX() {
        final String x = "libX11.so.6";
        xOpen = need(Native.fn(x, "XOpenDisplay", L, L), "XOpenDisplay");
        xCreate =
                need(
                        Native.fn(x, "XCreateSimpleWindow", L, L, L, I, I, I, I, I, L, L),
                        "XCreateSimpleWindow");
        xMap = need(Native.fn(x, "XMapWindow", I, L, L), "XMapWindow");
        xUnmap = need(Native.fn(x, "XUnmapWindow", I, L, L), "XUnmapWindow");
        xSync = need(Native.fn(x, "XSync", I, L, I), "XSync");
        need(Native.fn(x, "XResizeWindow", I, L, L, I, I), "XResizeWindow");
        xBackNone =
                need(
                        Native.fn(x, "XSetWindowBackgroundPixmap", I, L, L, L),
                        "XSetWindowBackgroundPixmap");
        xGetXcb = need(Native.fn("libX11-xcb.so.1", "XGetXCBConnection", L, L), "libX11-xcb");
        xcbGenId = need(Native.fn("libxcb.so.1", "xcb_generate_id", I, L), "xcb_generate_id");
        xcbRegister =
                need(
                        Native.fn("libxcb.so.1", "xcb_register_for_special_xge", L, L, L, I, L),
                        "xcb special events");
        xcbPoll =
                need(
                        Native.fn("libxcb.so.1", "xcb_poll_for_special_event", L, L, L),
                        "xcb_poll_for_special_event");
        xcbFlush = need(Native.fn("libxcb.so.1", "xcb_flush", I, L), "xcb_flush");
        xcbSelect =
                need(
                        Native.fn("libxcb-present.so.0", "xcb_present_select_input", I, L, I, L, I),
                        "libxcb-present");
        cFree = need(Native.fn(null, "free", null, L), "free");
    }

    private static void presentEvents() throws Throwable {
        xcb = (long) xGetXcb.invoke(dpy);
        final long ext = Native.sym("libxcb-present.so.0", "xcb_present_id");
        if (xcb == 0L || ext == 0L) {
            throw new IllegalStateException("no X11 Present extension");
        }
        final int eid = (int) xcbGenId.invoke(xcb);
        special = (long) xcbRegister.invoke(xcb, ext, eid, 0L);
        xcbSelect.invoke(xcb, eid, child, 2);
        xcbFlush.invoke(xcb);
    }

    private static int pollPresent() throws Throwable {
        int mode = -1;
        for (; ; ) {
            final long ev = (long) xcbPoll.invoke(xcb, special);
            if (ev == 0L) {
                return mode;
            }
            final ByteBuffer e = Native.at(ev, 32);
            if (e != null && (e.getShort(8) & 0xFFFF) == 1 && e.get(10) == 0) {
                mode = e.get(11) & 0xFF;
            }
            cFree.invoke(ev);
        }
    }

    private static void linkVk() {
        createInstance = vk("vkCreateInstance", I, L, L, L);
        enumPhys = vk("vkEnumeratePhysicalDevices", I, L, L, L);
        physProps2 = vk("vkGetPhysicalDeviceProperties2", null, L, L);
        queueFamProps = vk("vkGetPhysicalDeviceQueueFamilyProperties", null, L, L, L);
        memProps = vk("vkGetPhysicalDeviceMemoryProperties", null, L, L);
        formatProps = vk("vkGetPhysicalDeviceFormatProperties", null, L, I, L);
        physFeatures2 = vk("vkGetPhysicalDeviceFeatures2", null, L, L);
        enumDevExt = vk("vkEnumerateDeviceExtensionProperties", I, L, L, L, L);
        createDevice = vk("vkCreateDevice", I, L, L, L, L);
        getQueue = vk("vkGetDeviceQueue", null, L, I, I, L);
        createXlibSurface = vk("vkCreateXlibSurfaceKHR", I, L, L, L, L);
        surfSupport = vk("vkGetPhysicalDeviceSurfaceSupportKHR", I, L, I, L, L);
        surfCaps = vk("vkGetPhysicalDeviceSurfaceCapabilitiesKHR", I, L, L, L);
        surfFormats = vk("vkGetPhysicalDeviceSurfaceFormatsKHR", I, L, L, L, L);
        surfModes = vk("vkGetPhysicalDeviceSurfacePresentModesKHR", I, L, L, L, L);
        createSwapchain = vk("vkCreateSwapchainKHR", I, L, L, L, L);
        swapImages = vk("vkGetSwapchainImagesKHR", I, L, L, L, L);
        acquire = vk("vkAcquireNextImageKHR", I, L, L, L, L, L, L);
        queuePresent = vk("vkQueuePresentKHR", I, L, L);
        createView = vk("vkCreateImageView", I, L, L, L, L);
        createBuffer = vk("vkCreateBuffer", I, L, L, L, L);
        bufReq = vk("vkGetBufferMemoryRequirements", null, L, L, L);
        allocMem = vk("vkAllocateMemory", I, L, L, L, L);
        bindBufMem = vk("vkBindBufferMemory", I, L, L, L, L);
        mapMem = vk("vkMapMemory", I, L, L, L, L, I, L);
        createShader = vk("vkCreateShaderModule", I, L, L, L, L);
        createDsl = vk("vkCreateDescriptorSetLayout", I, L, L, L, L);
        createPl = vk("vkCreatePipelineLayout", I, L, L, L, L);
        createCompute = vk("vkCreateComputePipelines", I, L, L, I, L, L, L);
        createPool = vk("vkCreateDescriptorPool", I, L, L, L, L);
        allocSets = vk("vkAllocateDescriptorSets", I, L, L, L);
        updateSets = vk("vkUpdateDescriptorSets", null, L, I, L, I, L);
        createCmdPool = vk("vkCreateCommandPool", I, L, L, L, L);
        allocCmd = vk("vkAllocateCommandBuffers", I, L, L, L);
        beginCmd = vk("vkBeginCommandBuffer", I, L, L);
        endCmd = vk("vkEndCommandBuffer", I, L);
        resetCmd = vk("vkResetCommandBuffer", I, L, I);
        cmdBindPipe = vk("vkCmdBindPipeline", null, L, I, L);
        cmdBindSets = vk("vkCmdBindDescriptorSets", null, L, I, L, I, I, L, I, L);
        cmdPush = vk("vkCmdPushConstants", null, L, L, I, I, I, L);
        cmdDispatch = vk("vkCmdDispatch", null, L, I, I, I);
        cmdBarrier = vk("vkCmdPipelineBarrier", null, L, I, I, I, I, L, I, L, I, L);
        cmdCopyBufImg = vk("vkCmdCopyBufferToImage", null, L, L, L, I, I, L);
        vk("vkCmdClearColorImage", null, L, L, I, L, I, L);
        queueSubmit = vk("vkQueueSubmit", I, L, I, L, L);
        createFence = vk("vkCreateFence", I, L, L, L, L);
        waitFences = vk("vkWaitForFences", I, L, I, L, I, L);
        resetFences = vk("vkResetFences", I, L, I, L);
        vk("vkGetFenceStatus", I, L, L);
        getDevProc = vk("vkGetDeviceProcAddr", L, L, L);
    }

    private static MethodHandle setenv, getenv, unsetenv;

    private static String env(String k) throws Throwable {
        reset();
        final long p = (long) getenv.invoke(str(k));
        if (p == 0L) {
            return null;
        }
        final ByteBuffer b = Native.at(p, 4096);
        final StringBuilder r = new StringBuilder();
        for (int i = 0; i < 4096 && b.get(i) != 0; i++) {
            r.append((char) b.get(i));
        }
        return r.toString();
    }

    private static void device() throws Throwable {
        setenv = need(Native.fn(null, "setenv", I, L, L, I), "setenv");
        getenv = need(Native.fn(null, "getenv", L, L), "getenv");
        unsetenv = need(Native.fn(null, "unsetenv", I, L), "unsetenv");
        final String had = env("RADV_DEBUG");
        reset();
        setenv.invoke(
                str("RADV_DEBUG"),
                str(
                        had == null || had.isEmpty()
                                ? "nodcc,nodisplaydcc"
                                : had + ",nodcc,nodisplaydcc"),
                1);
        try {
            reset();
            final long app = al(48);
            final long name = str("Nyxel scan-out");
            pL(app + 16, name);
            pL(app + 32, name);
            pI(app + 44, (1 << 22) | (2 << 12));
            final long exts = al(16);
            pL(exts, str("VK_KHR_surface"));
            pL(exts + 8, str("VK_KHR_xlib_surface"));
            final long ci = al(64);
            pI(ci, 1);
            pL(ci + 24, app);
            pI(ci + 48, 2);
            pL(ci + 56, exts);
            final long pInst = al(8);
            ok((int) createInstance.invoke(ci, 0L, pInst), "vkCreateInstance");
            inst = gL(pInst);
        } finally {
            reset();
            if (had == null) {
                unsetenv.invoke(str("RADV_DEBUG"));
            } else {
                setenv.invoke(str("RADV_DEBUG"), str(had), 1);
            }
        }
        final ByteBuffer glDev = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        final ByteBuffer glDrv = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        glGetUuid.invoke(0x9597, glDev);
        glGetUuid.invoke(0x9598, glDrv);
        final boolean haveGl = (int) glGetError.invoke() == 0;
        reset();
        final long pn = al(4);
        ok((int) enumPhys.invoke(inst, pn, 0L), "vkEnumeratePhysicalDevices");
        final int n = Math.min(16, gI(pn));
        final long arr = al(8 * Math.max(1, n));
        ok((int) enumPhys.invoke(inst, pn, arr), "vkEnumeratePhysicalDevices");
        long pick = 0L;
        for (int i = 0; i < n && pick == 0L; i++) {
            final long pd = gL(arr + 8L * i);
            final long id = al(64);
            pI(id, 1000071004);
            final long p2 = al(840);
            pI(p2, 1000059001);
            pL(p2 + 8, id);
            physProps2.invoke(pd, p2);
            boolean same = true;
            if (haveGl) {
                for (int k = 0; k < 16; k++) {
                    same &=
                            sb.get(o(id) + 16 + k) == glDev.get(k)
                                    && sb.get(o(id) + 32 + k) == glDrv.get(k);
                }
            } else {
                same = gI(p2 + 16 + 16) == 2;
            }
            if (same) {
                pick = pd;
            }
        }
        if (pick == 0L) {
            throw new IllegalStateException(
                    "the GPU OpenGL renders with is not among Vulkan's devices");
        }
        phys = pick;
        reset();
        final long qn = al(4);
        queueFamProps.invoke(phys, qn, 0L);
        final int nq = Math.min(16, gI(qn));
        final long qp = al(24 * Math.max(1, nq));
        queueFamProps.invoke(phys, qn, qp);
        famGfx = -1;
        famComp = -1;
        for (int i = 0; i < nq; i++) {
            final int fl = gI(qp + 24L * i);
            if ((fl & 1) != 0 && famGfx < 0) {
                famGfx = i;
            }
            if ((fl & 2) != 0 && (fl & 1) == 0 && famComp < 0) {
                famComp = i;
            }
        }
        if (famGfx < 0) {
            throw new IllegalStateException("no graphics queue");
        }
        if (famComp < 0) {
            famComp = famGfx;
        }
        final long en = al(4);
        ok((int) enumDevExt.invoke(phys, 0L, en, 0L), "vkEnumerateDeviceExtensionProperties");
        final int ne = Math.min(512, gI(en));
        final java.util.HashSet<String> have = new java.util.HashSet<>();
        final long ep = al(260 * Math.max(1, ne));
        ok((int) enumDevExt.invoke(phys, 0L, en, ep), "vkEnumerateDeviceExtensionProperties");
        for (int i = 0; i < ne; i++) {
            have.add(cstr(ep + 260L * i, 256));
        }
        for (String e : new String[] {"VK_KHR_swapchain", "VK_KHR_external_memory_fd"}) {
            if (!have.contains(e)) {
                throw new IllegalStateException("the GPU has no " + e);
            }
        }
        final boolean clockExt = have.contains("VK_KHR_shader_clock");
        final long clk = al(24);
        pI(clk, 1000181000);
        final long f2 = al(240);
        pI(f2, 1000059000);
        if (clockExt) {
            pL(f2 + 8, clk);
        }
        physFeatures2.invoke(phys, f2);
        final boolean devClock = clockExt && gI(clk + 20) != 0;
        final boolean int64 = gI(f2 + 16 + 160) != 0;
        final boolean noFormat = gI(f2 + 16 + 128) != 0;
        chaseOk = devClock && int64 && noFormat;
        final long f2on = al(240);
        pI(f2on, 1000059000);
        final long clkOn = al(24);
        pI(clkOn, 1000181000);
        if (chaseOk) {
            pL(f2on + 8, clkOn);
            pI(clkOn + 20, 1);
            pI(f2on + 16 + 160, 1);
            pI(f2on + 16 + 128, 1);
        }
        final long prio = al(8);
        pF(prio, 1.0F);
        pF(prio + 4, 1.0F);
        final long qci = al(80);
        pI(qci, 2);
        pI(qci + 20, famGfx);
        pI(qci + 24, 1);
        pL(qci + 32, prio);
        int nqc = 1;
        if (famComp != famGfx) {
            pI(qci + 40, 2);
            pI(qci + 40 + 20, famComp);
            pI(qci + 40 + 24, 1);
            pL(qci + 40 + 32, prio);
            nqc = 2;
        }
        semExt = have.contains("VK_KHR_external_semaphore_fd");
        final java.util.ArrayList<String> wl =
                new java.util.ArrayList<>(
                        java.util.List.of("VK_KHR_swapchain", "VK_KHR_external_memory_fd"));
        if (clockExt) {
            wl.add("VK_KHR_shader_clock");
        }
        if (semExt) {
            wl.add("VK_KHR_external_semaphore_fd");
        }
        final String[] want = wl.toArray(new String[0]);
        final long dext = al(8 * want.length);
        for (int i = 0; i < want.length; i++) {
            pL(dext + 8L * i, str(want[i]));
        }
        final long dci = al(72);
        pI(dci, 3);
        pL(dci + 8, f2on);
        pI(dci + 20, nqc);
        pL(dci + 24, qci);
        pI(dci + 48, want.length);
        pL(dci + 56, dext);
        final long pDev = al(8);
        ok((int) createDevice.invoke(phys, dci, 0L, pDev), "vkCreateDevice");
        dev = gL(pDev);
        final long pq = al(8);
        getQueue.invoke(dev, famComp, 0, pq);
        qComp = gL(pq);
        getMemFd =
                need(
                        Native.fnAt(
                                (long) getDevProc.invoke(dev, str("vkGetMemoryFdKHR")), I, L, L, L),
                        "vkGetMemoryFdKHR");
    }

    private static void swapchain() throws Throwable {
        reset();
        final long xs = al(40);
        pI(xs, 1000004000);
        pL(xs + 24, dpy);
        pL(xs + 32, child);
        final long ps = al(8);
        ok((int) createXlibSurface.invoke(inst, xs, 0L, ps), "vkCreateXlibSurfaceKHR");
        surface = gL(ps);
        final long sup = al(4);
        famPres = -1;
        for (int f : new int[] {famComp, famGfx}) {
            ok(
                    (int) surfSupport.invoke(phys, f, surface, sup),
                    "vkGetPhysicalDeviceSurfaceSupportKHR");
            if (gI(sup) != 0) {
                famPres = f;
                break;
            }
        }
        if (famPres < 0) {
            throw new IllegalStateException("no queue can present to the window");
        }
        final long pq = al(8);
        getQueue.invoke(dev, famPres, 0, pq);
        qPres = gL(pq);
        final long caps = al(52);
        ok((int) surfCaps.invoke(phys, surface, caps), "surface capabilities");
        final int minImg = gI(caps);
        final int maxImg = gI(caps + 4);
        final int usageOk = gI(caps + 48);
        final int transform = gI(caps + 40);
        final long fc = al(4);
        ok((int) surfFormats.invoke(phys, surface, fc, 0L), "surface formats");
        final int nf = Math.min(64, gI(fc));
        final long fa = al(8 * Math.max(1, nf));
        ok((int) surfFormats.invoke(phys, surface, fc, fa), "surface formats");
        boolean bgra = false;
        for (int i = 0; i < nf; i++) {
            bgra |= gI(fa + 8L * i) == 44 && gI(fa + 8L * i + 4) == 0;
        }
        if (!bgra) {
            throw new IllegalStateException("the window takes no B8G8R8A8 picture");
        }
        final long mc = al(4);
        ok((int) surfModes.invoke(phys, surface, mc, 0L), "present modes");
        final int nm = Math.min(16, gI(mc));
        final long ma = al(4 * Math.max(1, nm));
        ok((int) surfModes.invoke(phys, surface, mc, ma), "present modes");
        boolean immediate = false;
        for (int i = 0; i < nm; i++) {
            immediate |= gI(ma + 4L * i) == 0;
        }
        final long fp = al(12);
        formatProps.invoke(phys, 44, fp);
        final boolean storage = (usageOk & 8) != 0 && (gI(fp + 4) & 2) != 0;
        chaseOk &= storage;
        final long fams = al(8);
        pI(fams, famComp);
        pI(fams + 4, famPres);
        final long sci = al(104);
        pI(sci, 1000001000);
        pL(sci + 24, surface);
        pI(sci + 32, Math.max(2, Math.min(maxImg == 0 ? 8 : maxImg, Math.max(minImg, 2))));
        pI(sci + 36, 44);
        pI(sci + 44, w);
        pI(sci + 48, h);
        pI(sci + 52, 1);
        pI(sci + 56, 2 | 16 | (storage ? 8 : 0));
        if (famPres != famComp) {
            pI(sci + 60, 1);
            pI(sci + 64, 2);
            pL(sci + 72, fams);
        }
        pI(sci + 80, (transform & 1) != 0 ? 1 : transform);
        pI(sci + 84, 1);
        pI(sci + 88, immediate ? 0 : 2);
        final long psw = al(8);
        ok((int) createSwapchain.invoke(dev, sci, 0L, psw), "vkCreateSwapchainKHR");
        swapchain = gL(psw);
        final long ic = al(4);
        ok((int) swapImages.invoke(dev, swapchain, ic, 0L), "swap chain images");
        nImg = Math.min(16, gI(ic));
        final long ia = al(8 * nImg);
        ok((int) swapImages.invoke(dev, swapchain, ic, ia), "swap chain images");
        images = new long[nImg];
        views = new long[nImg];
        for (int i = 0; i < nImg; i++) {
            images[i] = gL(ia + 8L * i);
            if (storage) {
                final long vci = al(80);
                pI(vci, 15);
                pL(vci + 24, images[i]);
                pI(vci + 32, 1);
                pI(vci + 36, 44);
                pI(vci + 56, 1);
                pI(vci + 64, 1);
                pI(vci + 72, 1);
                final long pv = al(8);
                ok((int) createView.invoke(dev, vci, 0L, pv), "vkCreateImageView");
                views[i] = gL(pv);
            }
        }
    }

    private static int memType(int bits, int want, int avoid) throws Throwable {
        final long mp = al(520);
        memProps.invoke(phys, mp);
        final int n = gI(mp);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                final int fl = gI(mp + 4 + 8L * i);
                if ((bits & (1 << i)) != 0
                        && (fl & want) == want
                        && (pass == 1 || (fl & avoid) == 0)) {
                    return i;
                }
            }
        }
        throw new IllegalStateException("no memory type " + want);
    }

    private static void buffers(int bw, int bh) throws Throwable {
        capA =
                (int)
                        Math.min(
                                Integer.MAX_VALUE / 16,
                                (long) (bw * 1.3 + 64) * (long) (bh * 1.3 + 64));
        slotW = capA + w * h;
        stagingOff = 3 * slotW * 4;
        picSize = (long) stagingOff + (long) w * h * 4L;
        reset();
        final long ext = al(24);
        pI(ext, 1000072000);
        pI(ext + 16, 1);
        final long bci = al(56);
        pI(bci, 12);
        pL(bci + 8, ext);
        pL(bci + 24, picSize);
        pI(bci + 32, 32 | 1 | 2);
        final long pb = al(8);
        ok((int) createBuffer.invoke(dev, bci, 0L, pb), "vkCreateBuffer");
        picBuf = gL(pb);
        final long req = al(24);
        bufReq.invoke(dev, picBuf, req);
        final long size = gL(req);
        final long ded = al(32);
        pI(ded, 1000127001);
        pL(ded + 24, picBuf);
        final long exp = al(24);
        pI(exp, 1000072002);
        pL(exp + 8, ded);
        pI(exp + 16, 1);
        final long mai = al(32);
        pI(mai, 5);
        pL(mai + 8, exp);
        pL(mai + 16, size);
        pI(mai + 24, memType(gI(req + 16), 1, 0));
        final long pm = al(8);
        ok((int) allocMem.invoke(dev, mai, 0L, pm), "vkAllocateMemory (pictures)");
        picMem = gL(pm);
        ok((int) bindBufMem.invoke(dev, picBuf, picMem, 0L), "vkBindBufferMemory");
        allocSize = size;
        reset();
        final long hci = al(56);
        pI(hci, 12);
        pL(hci + 24, 8192L);
        pI(hci + 32, 32);
        final long ph = al(8);
        ok((int) createBuffer.invoke(dev, hci, 0L, ph), "vkCreateBuffer (host)");
        hostBuf = gL(ph);
        final long hreq = al(24);
        bufReq.invoke(dev, hostBuf, hreq);
        final long hai = al(32);
        pI(hai, 5);
        pL(hai + 16, gL(hreq));
        pI(hai + 24, memType(gI(hreq + 16), 2 | 4, 1));
        final long phm = al(8);
        ok((int) allocMem.invoke(dev, hai, 0L, phm), "vkAllocateMemory (host)");
        hostMem = gL(phm);
        ok((int) bindBufMem.invoke(dev, hostBuf, hostMem, 0L), "vkBindBufferMemory (host)");
        final long pp = al(8);
        ok((int) mapMem.invoke(dev, hostMem, 0L, 8192L, 0, pp), "vkMapMemory");
        H = Native.at(gL(pp), 8192);
        for (int i = 0; i < 8192; i += 4) {
            H.putInt(i, 0);
        }
    }

    private static long allocSize;

    private static void importGl() throws Throwable {
        reset();
        final long gi = al(32);
        pI(gi, 1000074002);
        pL(gi + 16, picMem);
        pI(gi + 24, 1);
        final long pfd = al(4);
        ok((int) getMemFd.invoke(dev, gi, pfd), "vkGetMemoryFdKHR");
        final int fd = gI(pfd);
        glGetError.invoke();
        glMem = (int) glCreateMem.invoke();
        glMemParam.invoke(glMem, 0x9581, new int[] {1});
        glImportFd.invoke(glMem, allocSize, 0x9586, fd);
        glBuf = (int) glCreateBuffers.invoke();
        glBufStorageMem.invoke(glBuf, picSize, glMem, 0L);
        final int e = (int) glGetError.invoke();
        if (e != 0) {
            throw new IllegalStateException(
                    "OpenGL could not take the shared buffer (GL error 0x"
                            + Integer.toHexString(e)
                            + ")");
        }
    }

    private static void commands() throws Throwable {
        reset();
        final long cpi = al(24);
        pI(cpi, 39);
        pI(cpi + 16, 2);
        pI(cpi + 20, famComp);
        final long pp = al(8);
        ok((int) createCmdPool.invoke(dev, cpi, 0L, pp), "vkCreateCommandPool");
        cmdPool = gL(pp);
        final long cai = al(32);
        pI(cai, 40);
        pL(cai + 16, cmdPool);
        pI(cai + 28, RING);
        final long cbs = al(8 * RING);
        ok((int) allocCmd.invoke(dev, cai, cbs), "vkAllocateCommandBuffers");
        final long fci = al(24);
        pI(fci, 8);
        pI(fci + 16, 1);
        for (int i = 0; i < RING; i++) {
            ringCb[i] = gL(cbs + 8L * i);
            final long pf = al(8);
            ok((int) createFence.invoke(dev, fci, 0L, pf), "vkCreateFence");
            ringFence[i] = gL(pf);
        }
        final long pf = al(8);
        ok((int) createFence.invoke(dev, fci, 0L, pf), "vkCreateFence");
        chaseFence = gL(pf);
        final long pa = al(8);
        ok((int) createFence.invoke(dev, fci, 0L, pa), "vkCreateFence");
        acqFence = gL(pa);
    }

    private static long acqFence;

    private static final String SPV =
            "AwIjBwAFAQALAAgASQIAAAAAAAARAAIAAQAAABEAAgALAAAAEQACADgAAAARAAIAvxMAAAoABwBTUFZfS0hSX3NoYWRlcl9jbG9jawAAAAALAAYAAQAAAEdMU0wuc3RkLjQ1MAAAAAAOAAMAAAAAAAEAAAAPAAsABQAAAAQAAABtYWluAAAAAAkAAAAWAAAAJQAAAC8BAABhAQAAIAIAABAABgAEAAAAEQAAAAABAAABAAAAAQAAAAMAAwACAAAAzAEAAAQABwBHTF9BUkJfZ3B1X3NoYWRlcl9pbnQ2NAAEAAkAR0xfRVhUX3NoYWRlcl9yZWFsdGltZV9jbG9jawAAAAAFAAQABAAAAG1haW4AAAAABQADAAcAAABQQwAABgAFAAcAAAAAAAAAYmFuZAAAAAAGAAQABwAAAAEAAAB5MAAABgAEAAcAAAACAAAAeTEAAAYABQAHAAAAAwAAAG1vZGUAAAAABQADAAkAAABwYwAABQAIABYAAABnbF9HbG9iYWxJbnZvY2F0aW9uSUQAAAAFAAMAIAAAAGMAAAAFAAQAIwAAAEhvc3QAAAAABgAEACMAAAAAAAAAaAAAAAUAAwAlAAAAAAAAAAUAAwA/AAAAZGwAAAUAAwBQAAAAbGltAAUAAwBSAAAAbm93AAUAAwBVAAAAbgAAAAUAAwB/AAAAawAAAAUAAwCAAAAAYncAAAUAAwCBAAAAYmgAAAUAAwCCAAAAdwAAAAUAAwCDAAAAaGgAAAUABACEAAAAc2xvdFcAAAAFAAQAhQAAAGNhcEEAAAAABQADAIoAAABNAAAABQAEAJMAAAB0YW5IAAAAAAUAAwCVAAAAb2ZmAAUAAwCZAAAAdnIAAAUAAwCcAAAAdAAAAAUAAwClAAAAczEAAAUABAAkAQAAcm93cwAAAAAFAAQAKgEAAHRvdGFsAAAABQAEAC4BAABzdHJpZGUAAAUABwAvAQAAZ2xfTnVtV29ya0dyb3VwcwAAAAAFAAQANAEAAGJhc2VBAAAABQAEADgBAABiYXNlQwAAAAUAAwA8AQAAYnMAAAUAAwBCAQAAaQAAAAUAAwBNAQAAeAAAAAUAAwBRAQAAeXQAAAUAAwBYAQAAZ3kAAAUAAwBdAQAAYwAAAAUABABfAQAAUGljcwAAAAAGAAQAXwEAAAAAAABweAAABQADAGEBAAAAAAAABQADAG0BAABxAAAABQADAH8BAABhAAAABQADAI0BAABjb2wABQADAJcBAABxZgAABQADAKIBAABuZGMABQADAKsBAABkMAAABQADAL4BAABwAAAABQADAM0BAABkAAAABQADANEBAABlAAAABQADAPgBAAB3dwAABQADAAcCAAB0cAAABQAEACACAABvdXRJbWcAAAUAAwA2AgAAYwAAAEcAAwAHAAAAAgAAAEgABQAHAAAAAAAAACMAAAAAAAAASAAFAAcAAAABAAAAIwAAAAQAAABIAAUABwAAAAIAAAAjAAAACAAAAEgABQAHAAAAAwAAACMAAAAMAAAARwAEABYAAAALAAAAHAAAAEcABAAiAAAABgAAAAQAAABHAAMAIwAAAAIAAABIAAQAIwAAAAAAAAAVAAAASAAEACMAAAAAAAAAFwAAAEgABQAjAAAAAAAAACMAAAAAAAAARwADACUAAAAVAAAARwADACUAAAAXAAAARwAEACUAAAAhAAAAAgAAAEcABAAlAAAAIgAAAAAAAABHAAQALwEAAAsAAAAYAAAARwAEAF4BAAAGAAAABAAAAEcAAwBfAQAAAgAAAEgABABfAQAAAAAAABcAAABIAAQAXwEAAAAAAAAYAAAASAAFAF8BAAAAAAAAIwAAAAAAAABHAAMAYQEAABcAAABHAAMAYQEAABgAAABHAAQAYQEAACEAAAABAAAARwAEAGEBAAAiAAAAAAAAAEcAAwAgAgAAGQAAAEcABAAgAgAAIQAAAAAAAABHAAQAIAIAACIAAAAAAAAARwAEAEgCAAALAAAAGQAAABMAAgACAAAAIQADAAMAAAACAAAAFQAEAAYAAAAgAAAAAAAAAB4ABgAHAAAABgAAAAYAAAAGAAAABgAAACAABAAIAAAACQAAAAcAAAA7AAQACAAAAAkAAAAJAAAAFQAEAAoAAAAgAAAAAQAAACsABAAKAAAACwAAAAMAAAAgAAQADAAAAAkAAAAGAAAAKwAEAAYAAAAPAAAAAQAAABQAAgAQAAAAFwAEABQAAAAGAAAAAwAAACAABAAVAAAAAQAAABQAAAA7AAQAFQAAABYAAAABAAAAKwAEAAYAAAAXAAAAAAAAACAABAAYAAAAAQAAAAYAAAAXAAQAHgAAAAYAAAACAAAAIAAEAB8AAAAHAAAAHgAAAB0AAwAiAAAABgAAAB4AAwAjAAAAIgAAACAABAAkAAAADAAAACMAAAA7AAQAJAAAACUAAAAMAAAAKwAEAAoAAAAmAAAAAAAAACsABAAKAAAAJwAAABoAAAAgAAQAKAAAAAcAAAAGAAAAIAAEACsAAAAMAAAABgAAACsABAAKAAAALQAAABsAAAArAAQABgAAADQAAAACAAAAFQAEAD0AAABAAAAAAAAAACAABAA+AAAABwAAAD0AAAArAAQABgAAAEAAAAAgAAAAKwAEAAYAAABHAAAAIQAAACsABAAGAAAAXwAAAAAJPQArAAQACgAAAGUAAAABAAAAKwAEAAYAAABoAAAA/w8AACsABQA9AAAAdgAAANAHAAAAAAAAKwAEAAoAAAB7AAAAGQAAABYAAwCGAAAAIAAAABcABACHAAAAhgAAAAMAAAAYAAQAiAAAAIcAAAADAAAAIAAEAIkAAAAHAAAAiAAAACsABACGAAAAiwAAAAAAgD8rAAQAhgAAAIwAAAAAAAAALAAGAIcAAACNAAAAiwAAAIwAAACMAAAALAAGAIcAAACOAAAAjAAAAIsAAACMAAAALAAGAIcAAACPAAAAjAAAAIwAAACLAAAALAAGAIgAAACQAAAAjQAAAI4AAACPAAAAFwAEAJEAAACGAAAAAgAAACAABACSAAAABwAAAJEAAAAsAAUAkQAAAJQAAACLAAAAiwAAACwABQCRAAAAlgAAAIwAAACMAAAAFwAEAJcAAACGAAAABAAAACAABACYAAAABwAAAJcAAAAsAAcAlwAAAJoAAACMAAAAjAAAAIwAAACMAAAAIAAEAJsAAAAHAAAACgAAACsABAAKAAAAowAAAEAAAAArAAQACgAAAKgAAAACAAAAKwAEAAoAAACuAAAABAAAACsABAAKAAAAsgAAAAUAAAArAAQACgAAALYAAAAGAAAAKwAEAAoAAAC6AAAABwAAACsABAAKAAAAvgAAAAgAAAArAAQACgAAAMIAAAAJAAAAKwAEAAoAAADGAAAACgAAACsABAAKAAAAygAAAAsAAAArAAQACgAAANIAAAAMAAAAKwAEAAoAAADWAAAADQAAACsABAAKAAAA2wAAAA4AAAArAAQACgAAAN4AAAAPAAAAKwAEAAoAAADhAAAAEAAAACsABAAKAAAA5QAAABEAAAArAAQACgAAAOoAAAASAAAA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";

    private static void pipeline() throws Throwable {
        final byte[] code = java.util.Base64.getDecoder().decode(SPV);
        reset();
        final long c = al(code.length);
        for (int i = 0; i < code.length; i++) {
            sb.put(o(c) + i, code[i]);
        }
        final long smi = al(40);
        pI(smi, 16);
        pL(smi + 24, code.length);
        pL(smi + 32, c);
        final long pm = al(8);
        ok((int) createShader.invoke(dev, smi, 0L, pm), "vkCreateShaderModule");
        final long module = gL(pm);
        final long binds = al(72);
        for (int i = 0; i < 3; i++) {
            pI(binds + 24L * i, i);
            pI(binds + 24L * i + 4, i == 0 ? 3 : 7);
            pI(binds + 24L * i + 8, 1);
            pI(binds + 24L * i + 12, 32);
        }
        final long dli = al(32);
        pI(dli, 32);
        pI(dli + 20, 3);
        pL(dli + 24, binds);
        final long pd = al(8);
        ok((int) createDsl.invoke(dev, dli, 0L, pd), "vkCreateDescriptorSetLayout");
        final long dsl = gL(pd);
        final long pcr = al(12);
        pI(pcr, 32);
        pI(pcr + 8, 16);
        final long dslArr = al(8);
        pL(dslArr, dsl);
        final long pli = al(48);
        pI(pli, 30);
        pI(pli + 20, 1);
        pL(pli + 24, dslArr);
        pI(pli + 32, 1);
        pL(pli + 40, pcr);
        final long ppl = al(8);
        ok((int) createPl.invoke(dev, pli, 0L, ppl), "vkCreatePipelineLayout");
        plLayout = gL(ppl);
        final long cpci = al(96);
        pI(cpci, 29);
        pI(cpci + 24, 18);
        pI(cpci + 24 + 20, 32);
        pL(cpci + 24 + 24, module);
        pL(cpci + 24 + 32, str("main"));
        pL(cpci + 72, plLayout);
        pI(cpci + 88, -1);
        final long pp = al(8);
        ok((int) createCompute.invoke(dev, 0L, 1, cpci, 0L, pp), "vkCreateComputePipelines");
        pipe = gL(pp);
        final long sizes = al(16);
        pI(sizes, 3);
        pI(sizes + 4, nImg);
        pI(sizes + 8, 7);
        pI(sizes + 12, 2 * nImg);
        final long dpi = al(40);
        pI(dpi, 33);
        pI(dpi + 20, nImg);
        pI(dpi + 24, 2);
        pL(dpi + 32, sizes);
        final long pdp = al(8);
        ok((int) createPool.invoke(dev, dpi, 0L, pdp), "vkCreateDescriptorPool");
        dsPool = gL(pdp);
        final long layouts = al(8 * nImg);
        for (int i = 0; i < nImg; i++) {
            pL(layouts + 8L * i, dsl);
        }
        final long dai = al(40);
        pI(dai, 34);
        pL(dai + 16, dsPool);
        pI(dai + 24, nImg);
        pL(dai + 32, layouts);
        final long ps = al(8 * nImg);
        ok((int) allocSets.invoke(dev, dai, ps), "vkAllocateDescriptorSets");
        sets = new long[nImg];
        for (int i = 0; i < nImg; i++) {
            sets[i] = gL(ps + 8L * i);
            final long ii = al(24);
            pL(ii + 8, views[i]);
            pI(ii + 16, 1);
            final long b1 = al(24);
            pL(b1, picBuf);
            pL(b1 + 16, -1L);
            final long b2 = al(24);
            pL(b2, hostBuf);
            pL(b2 + 16, -1L);
            final long wr = al(64 * 3);
            for (int k = 0; k < 3; k++) {
                final long x = wr + 64L * k;
                pI(x, 35);
                pL(x + 16, sets[i]);
                pI(x + 24, k);
                pI(x + 32, 1);
                pI(x + 36, k == 0 ? 3 : 7);
                if (k == 0) {
                    pL(x + 40, ii);
                } else {
                    pL(x + 48, k == 1 ? b1 : b2);
                }
            }
            updateSets.invoke(dev, 3, wr, 0, 0L);
        }
    }

    private static long ringNext() throws Throwable {
        final int i = ringAt;
        ringAt = (ringAt + 1) % RING;
        reset();
        final long pf = al(8);
        pL(pf, ringFence[i]);
        waitFences.invoke(dev, 1, pf, 1, 100_000_000L);
        resetFences.invoke(dev, 1, pf);
        resetCmd.invoke(ringCb[i], 0);
        final long bi = al(32);
        pI(bi, 42);
        pI(bi + 16, 1);
        beginCmd.invoke(ringCb[i], bi);
        ringUsed = i;
        return ringCb[i];
    }

    private static int ringUsed;

    private static long submitRing(long cb, boolean wait) throws Throwable {
        endCmd.invoke(cb);
        reset();
        final long pc = al(8);
        pL(pc, cb);
        final long si = al(72);
        pI(si, 4);
        pI(si + 40, 1);
        pL(si + 48, pc);
        ok((int) queueSubmit.invoke(qComp, 1, si, ringFence[ringUsed]), "vkQueueSubmit");
        if (wait) {
            final long pf = al(8);
            pL(pf, ringFence[ringUsed]);
            waitFences.invoke(dev, 1, pf, 1, 200_000_000L);
        }
        return ringFence[ringUsed];
    }

    private static void barrier(
            long cb,
            int img,
            int oldL,
            int newL,
            int srcAcc,
            int dstAcc,
            int srcStage,
            int dstStage)
            throws Throwable {
        final long b = al(72);
        pI(b, 45);
        pI(b + 16, srcAcc);
        pI(b + 20, dstAcc);
        pI(b + 24, oldL);
        pI(b + 28, newL);
        pI(b + 32, -1);
        pI(b + 36, -1);
        pL(b + 40, images[img]);
        pI(b + 48, 1);
        pI(b + 56, 1);
        pI(b + 64, 1);
        cmdBarrier.invoke(cb, srcStage, dstStage, 0, 0, 0L, 0, 0L, 1, b);
    }

    private static void copyRows(long cb, int img, int gy0, int gy1) throws Throwable {
        copyRowsFrom(cb, img, gy0, gy1, stagingOff);
    }

    private static void copyRowsFrom(long cb, int img, int gy0, int gy1, long base)
            throws Throwable {
        final int n = gy1 - gy0;
        final long regs = al(56 * n);
        for (int k = 0; k < n; k++) {
            final int gy = gy0 + k;
            final long r = regs + 56L * k;
            pL(r, base + (long) gy * w * 4L);
            pI(r + 16, 1);
            pI(r + 28, 1);
            pI(r + 36, h - 1 - gy);
            pI(r + 44, w);
            pI(r + 48, 1);
            pI(r + 52, 1);
        }
        cmdCopyBufImg.invoke(cb, picBuf, images[img], 1, n, regs);
    }

    private static void glRead(
            int tex, int x, int y, int ww, int hh, int format, long dstOff, int bytes)
            throws Throwable {
        glBindBuffer.invoke(0x88EB, glBuf);
        glGetTexSub.invoke(tex, 0, x, y, 0, ww, hh, 1, format, 0x1401, bytes, dstOff);
        glBindBuffer.invoke(0x88EB, 0);
    }

    private static void glDone() throws Throwable {
        final long f = (long) glFence.invoke(0x9117, 0);
        glFlush.invoke();
        glWait.invoke(f, 1, 100_000_000L);
        glDelSync.invoke(f);
    }

    private static boolean enter(int fullTex, boolean wait) throws Throwable {
        if (!shown) {
            xMap.invoke(dpy, child);
            xSync.invoke(dpy, 0);
            shown = true;
            pollPresent();
        }
        reset();
        final long pIdx = al(4);
        final long pf = al(8);
        pL(pf, acqFence);
        resetFences.invoke(dev, 1, pf);
        final int ar = (int) acquire.invoke(dev, swapchain, 100_000_000L, 0L, acqFence, pIdx);
        if (ar != 0 && ar != 1000001003) {
            return false;
        }
        final int img = gI(pIdx);
        waitFences.invoke(dev, 1, pf, 1, 100_000_000L);
        glRead(fullTex, 0, 0, w, h, 0x80E1, stagingOff, w * h * 4);
        glDone();
        final long cb = ringNext();
        barrier(cb, img, 0, 1, 0, 4096, 1, 4096);
        copyRows(cb, img, 0, h);
        barrier(cb, img, 1, 1000001002, 4096, 0, 4096, 8192);
        submitRing(cb, true);
        reset();
        final long sw = al(8);
        pL(sw, swapchain);
        final long ix = al(4);
        pI(ix, img);
        final long pi = al(64);
        pI(pi, 1000001001);
        pI(pi + 32, 1);
        pL(pi + 40, sw);
        pL(pi + 48, ix);
        final int pr = (int) queuePresent.invoke(qPres, pi);
        if (pr < 0) {
            return false;
        }
        xcbFlush.invoke(xcb);
        final long cb2 = ringNext();
        barrier(cb2, img, 1000001002, 1, 0, 64 | 4096, 1, 2048 | 4096);
        submitRing(cb2, true);
        cur = img;
        chaseImg = -1;
        nextCheckAt = System.nanoTime() + 250_000_000L;
        if (!wait) {
            return true;
        }
        final long until = System.nanoTime() + 300_000_000L;
        while (System.nanoTime() < until) {
            final int m = pollPresent();
            if (m >= 0) {
                return m == 1;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(500_000L);
        }
        return false;
    }

    private static void hide() {
        try {
            if (shown) {
                xUnmap.invoke(dpy, child);
                xSync.invoke(dpy, 0);
                shown = false;
            }
        } catch (Throwable ignored) {
        }
    }

    static void leave() {
        if (state == 1 && shown) {
            if (chaseInFlight) {
                try {
                    H.putInt(0, 1);
                    reset();
                    final long pf = al(8);
                    pL(pf, chaseFence);
                    waitFences.invoke(dev, 1, pf, 1, 100_000_000L);
                } catch (Throwable ignored) {
                }
                H.putInt(0, 0);
                chaseInFlight = false;
            }
            hide();
        }
    }

    static boolean begin(int fullTex, int width, int height) {
        if (state != 1 || width != w || height != h || System.nanoTime() < leftUntil) {
            if (state == 1 && (width != w || height != h)) {
                leave();
                state = -1;
            }
            return false;
        }
        try {
            final int m = pollPresent();
            if (m == 0 || m == 3) {
                leave();
                leftUntil = System.nanoTime() + 5_000_000_000L;
                return false;
            }
            if (!shown) {
                if (!enter(fullTex, true)) {
                    hide();
                    leftUntil = System.nanoTime() + 5_000_000_000L;
                    return false;
                }
            } else if (System.nanoTime() >= nextCheckAt && settle(2_000_000L)) {
                if (!enter(fullTex, false)) {
                    leave();
                    leftUntil = System.nanoTime() + 5_000_000_000L;
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            state = -1;
            hide();
            Apex.LOG.warn("Scan-out failed; off", t);
            return false;
        }
    }

    static void fail(Throwable t) {
        Apex.LOG.warn(
                "Scan-out failed; off for this session (racing goes on with the swap or the front buffer)",
                t);
        try {
            if (chaseInFlight) {
                H.putInt(0, 1);
                reset();
                final long pf = al(8);
                pL(pf, chaseFence);
                waitFences.invoke(dev, 1, pf, 1, 100_000_000L);
                chaseInFlight = false;
            }
        } catch (Throwable ignored) {
        }
        hide();
        state = -1;
    }

    static void band(int tex, int yTop0, int yTop1) throws Throwable {
        final int gy0 = h - yTop1, gy1 = h - yTop0;
        glRead(
                tex,
                0,
                gy0,
                w,
                gy1 - gy0,
                0x80E1,
                stagingOff + (long) gy0 * w * 4L,
                (gy1 - gy0) * w * 4);
        glDone();
        final long cb = ringNext();
        barrier(cb, cur, 1, 1, 32768, 4096, 1, 4096);
        copyRows(cb, cur, gy0, gy1);
        barrier(cb, cur, 1, 1, 4096, 32768, 4096, 8192);
        submitRing(cb, false);
    }

    private static double devPerNs;
    private static long devRef, hostRef;
    private static int calPhase;
    private static long calA_dev, calA_host, calAt;
    private static int slot = -1;
    private static float picYaw, picPitch;

    static boolean chaseReady() {
        return state == 1 && chaseOk && calibrated;
    }

    private static long probe() throws Throwable {
        long best = Long.MAX_VALUE, bestDev = 0L, bestHost = 0L;
        for (int i = 0; i < 8; i++) {
            final long cb = ringNext();
            cmdBindPipe.invoke(cb, 1, pipe);
            final long ps = al(8);
            pL(ps, sets[0]);
            cmdBindSets.invoke(cb, 1, plLayout, 0, 1, ps, 0, 0L);
            final long pc = al(16);
            pI(pc + 12, 1);
            cmdPush.invoke(cb, plLayout, 32, 0, 16, pc);
            cmdDispatch.invoke(cb, 1, 1, 1);
            final long t1 = System.nanoTime();
            submitRing(cb, true);
            final long t2 = System.nanoTime();
            if (t2 - t1 < best) {
                best = t2 - t1;
                bestDev = (H.getInt(104) & 0xFFFFFFFFL) | ((long) H.getInt(108) << 32);
                bestHost = (t1 + t2) / 2;
            }
        }
        lastProbeHost = bestHost;
        return bestDev;
    }

    private static long lastProbeHost;

    static void calibrate() {
        if (state != 1 || !chaseOk || pipe == 0L) {
            return;
        }
        final long now = System.nanoTime();
        try {
            if (!settle(3_000_000L)) {
                return;
            }
            if (calPhase == 0) {
                calA_dev = probe();
                calA_host = lastProbeHost;
                calAt = now;
                calPhase = 1;
            } else if (now - calAt > 2_000_000_000L) {
                final long d = probe();
                final long hst = lastProbeHost;
                final double rate = (d - calA_dev) / (double) (hst - calA_host);
                if (rate > 1.0e-4 && rate < 100.0) {
                    devPerNs = rate;
                    devRef = d;
                    hostRef = hst;
                    calibrated = true;
                }
                calA_dev = d;
                calA_host = hst;
                calAt = now;
                calPhase = calibrated ? 2 : 1;
            }
        } catch (Throwable t) {
            chaseOk = false;
            Apex.LOG.warn("Scan-out: the GPU clock could not be read; no GPU chaser", t);
        }
    }

    static boolean calibrationDue() {
        return chaseOk
                && state == 1
                && (calPhase < 2 || System.nanoTime() - calAt > 30_000_000_000L);
    }

    private static long devOf(long host) {
        return devRef + (long) ((host - hostRef) * devPerNs);
    }

    static boolean publish(
            int warpTex,
            int bw,
            int bh,
            int frameTex,
            float tx,
            float ty,
            float off,
            int[] vrect,
            double yaw,
            double pitch,
            float[] cm)
            throws Throwable {
        if ((long) bw * bh > capA) {
            return false;
        }
        final int next = slot < 0 ? 0 : (slot + 1) % 3;
        final long base = (long) next * slotW * 4L;
        glRead(warpTex, 0, 0, bw, bh, 0x1908, base, bw * bh * 4);
        glRead(frameTex, 0, 0, w, h, 0x1908, base + (long) capA * 4L, w * h * 4);
        glDone();
        final int seq = H.getInt(4);
        H.putInt(4, seq + 1);
        VarHandle.fullFence();
        H.putInt(8, next);
        H.putFloat(48, tx);
        H.putFloat(52, ty);
        H.putInt(56, bw);
        H.putInt(60, bh);
        H.putFloat(64, off);
        H.putFloat(68, off);
        for (int i = 0; i < 4; i++) {
            H.putFloat(72 + 4 * i, vrect[i]);
        }
        H.putInt(88, w);
        H.putInt(92, h);
        H.putInt(112, slotW);
        H.putInt(116, capA);
        for (int i = 0; i < 9; i++) {
            H.putFloat(12 + 4 * i, cm[i]);
        }
        VarHandle.fullFence();
        H.putInt(4, seq + 2);
        slot = next;
        picYaw = (float) yaw;
        picPitch = (float) pitch;
        return true;
    }

    static double picYaw() {
        return picYaw;
    }

    static double picPitch() {
        return picPitch;
    }

    static void aim(float[] cm) {
        if (H == null) {
            return;
        }
        final int seq = H.getInt(4);
        H.putInt(4, seq + 1);
        VarHandle.fullFence();
        for (int i = 0; i < 9; i++) {
            H.putFloat(12 + 4 * i, cm[i]);
        }
        VarHandle.fullFence();
        H.putInt(4, seq + 2);
    }

    private static long chaseLead = 250_000L, lateSeen;
    private static int lastBands;
    private static long[] lastDeadline = new long[0];

    private static boolean settle(long ns) throws Throwable {
        if (!chaseInFlight) {
            return true;
        }
        reset();
        final long pf = al(8);
        pL(pf, chaseFence);
        if ((int) waitFences.invoke(dev, 1, pf, 1, ns) != 0) {
            return false;
        }
        long worst = 0L;
        for (int b = 0; b < lastBands; b++) {
            final long fin =
                    (H.getInt(2400 + 8 * b) & 0xFFFFFFFFL) | ((long) H.getInt(2404 + 8 * b) << 32);
            worst = Math.max(worst, fin - lastDeadline[b]);
        }
        final long worstNs = (long) (worst / devPerNs);
        if (worstNs > 0L && worstNs < 5_000_000L) {
            final long want = worstNs + 60_000L;
            chaseLead = want > chaseLead ? want : (long) (chaseLead * 0.98 + want * 0.02);
        }
        chaseInFlight = false;
        return true;
    }

    static boolean chase(long t0, double lineNs, int bands) throws Throwable {
        if (!chaseReady() || slot < 0) {
            return false;
        }
        if (!settle(2_000_000L)) {
            return false;
        }
        reset();
        final long pf = al(8);
        pL(pf, chaseFence);
        resetFences.invoke(dev, 1, pf);
        bands = Math.max(1, Math.min(256, bands));
        if (bands != chaseBands || cur != chaseImg || chaseCb.length < bands) {
            record(bands);
        }
        if (lastDeadline.length < bands) {
            lastDeadline = new long[256];
        }
        for (int b = 0; b < bands; b++) {
            final int y0 = b * h / bands;
            final long dl = devOf(t0 + (long) (y0 * lineNs) - chaseLead);
            lastDeadline[b] = dl;
            H.putInt(128 + 8 * b, (int) dl);
            H.putInt(132 + 8 * b, (int) (dl >>> 32));
        }
        VarHandle.fullFence();
        reset();
        final long pcs = al(8 * bands);
        final long sis = al(72 * bands);
        for (int b = 0; b < bands; b++) {
            pL(pcs + 8L * b, chaseCb[b]);
            final long si = sis + 72L * b;
            pI(si, 4);
            pI(si + 40, 1);
            pL(si + 48, pcs + 8L * b);
        }
        ok((int) queueSubmit.invoke(qComp, bands, sis, chaseFence), "vkQueueSubmit (chaser)");
        chaseInFlight = true;
        lastBands = bands;
        return true;
    }

    static int lateBands() {
        if (H == null) {
            return 0;
        }
        final int l = H.getInt(100);
        final int d = (int) (l - lateSeen);
        lateSeen = l;
        return d;
    }

    private static void record(int bands) throws Throwable {
        reset();
        if (chaseCb.length < 256) {
            final long cai = al(32);
            pI(cai, 40);
            pL(cai + 16, cmdPool);
            pI(cai + 28, 256);
            final long cbs = al(8 * 256);
            ok((int) allocCmd.invoke(dev, cai, cbs), "vkAllocateCommandBuffers (chaser)");
            chaseCb = new long[256];
            for (int i = 0; i < 256; i++) {
                chaseCb[i] = gL(cbs + 8L * i);
            }
        }
        final int rowsMax = (h + bands - 1) / bands + 1;
        chaseGroups = Math.max(1, Math.min(64, (w * rowsMax + 255) / 256));
        for (int b = 0; b < bands; b++) {
            reset();
            final long cb = chaseCb[b];
            resetCmd.invoke(cb, 0);
            final long bi = al(32);
            pI(bi, 42);
            beginCmd.invoke(cb, bi);
            barrier(cb, cur, 1, 1, 32768, 64, 1, 2048);
            cmdBindPipe.invoke(cb, 1, pipe);
            final long ps = al(8);
            pL(ps, sets[cur]);
            cmdBindSets.invoke(cb, 1, plLayout, 0, 1, ps, 0, 0L);
            final long pc = al(16);
            pI(pc, b);
            pI(pc + 4, b * h / bands);
            pI(pc + 8, (b + 1) * h / bands);
            pI(pc + 12, 2);
            cmdPush.invoke(cb, plLayout, 32, 0, 16, pc);
            cmdDispatch.invoke(cb, 1, 1, 1);
            final long mb = al(24);
            pI(mb, 46);
            pI(mb + 16, 64);
            pI(mb + 20, 32);
            cmdBarrier.invoke(cb, 2048, 2048, 0, 1, mb, 0, 0L, 0, 0L);
            pI(pc + 12, 0);
            cmdPush.invoke(cb, plLayout, 32, 0, 16, pc);
            cmdDispatch.invoke(cb, chaseGroups, 1, 1);
            barrier(cb, cur, 1, 1, 64, 32768, 2048, 8192);
            endCmd.invoke(cb);
        }
        chaseBands = bands;
        chaseImg = cur;
    }
}
