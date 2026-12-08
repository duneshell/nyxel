package dev.apex.terrain;

import dev.apex.gl.FrameFence;
import dev.apex.gl.Sync;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GL44;

public final class Terrain {
    public interface Host {
        int sectionCount();

        Object chunk(int cx, int cz);

        boolean empty(Object chunk, int sy);

        Object snapshot(
                Object[] chunks,
                int cx,
                int sy,
                int cz,
                boolean scanBlockEntities,
                ArrayList<Object> blockEntities);

        int blockEntityBlocks(Object snapshot);

        void build(
                Object snapshot,
                int cx,
                int sy,
                int cz,
                Mesh out,
                double camX,
                double camY,
                double camZ);

        void release(Object snapshot);

        void viewport(int[] out);
    }

    public static volatile java.util.function.LongSupplier uploadBudget = () -> 2_500_000L;
    public static volatile java.util.function.LongConsumer uploadSpent = ns -> {};
    public static volatile java.util.function.BooleanSupplier uploadLate = () -> false;
    public static int epoch;
    public static volatile int threads;
    public static volatile boolean gpuMesh = dev.apex.ApexConfig.gpuMesh;

    private static final int PLAIN = 0, QUEUED = 1, READY = 2, EMPTY = 3;
    private static final int TRANS = Mesh.TRANSLUCENT * Mesh.FACINGS + 6;

    static final class Sect {
        final int cx, cy, cz;
        volatile int ver;
        int state;
        boolean dead;
        int page = -1,
                quads,
                slot = -1,
                liveAt = -1,
                beAt = -1,
                transAt = -1,
                animAt = -1,
                animMask;
        int[] first, count;
        Sect twin;
        boolean transSheet;
        int beHidden;
        boolean noGpu;
        boolean held;
        long holdUntil;
        boolean beFree;
        boolean solid;
        int fails, retryAt;
        boolean retrying, failLogged;
        boolean snapPending;
        int shownVer;
        boolean urgentListed;
        int conn = Visibility.ALL;
        int gen;
        int sortEpoch, sortFirst = -1, sortCount;
        double sortX, sortY, sortZ;
        int transCount;
        int[] tallyCount;
        boolean tallyMerge;
        final int[] tn = new int[3];
        ArrayList<Object> blockEntities;

        Sect(int cx, int cy, int cz) {
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
        }
    }

    private abstract static class Task implements Comparable<Task> {
        float prio;

        Task(float prio) {
            this.prio = prio;
        }

        @Override
        public int compareTo(Task o) {
            return Float.compare(prio, o.prio);
        }
    }

    private static final class Job extends Task {
        final Sect s;
        final Object snap;
        final int ver;
        final ArrayList<Object> bes;
        final double camX, camY, camZ;

        Job(
                Sect s,
                Object snap,
                ArrayList<Object> bes,
                float prio,
                double camX,
                double camY,
                double camZ) {
            super(prio);
            this.s = s;
            this.snap = snap;
            this.ver = s.ver;
            this.bes = bes;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
        }
    }

    private static final class Result {
        Sect s;
        int ver;
        Mesh.Built built;
        ArrayList<Object> bes;
        Throwable failed;
        float sx, sy, sz, d2;
        boolean urgent;
    }

    private final Host host;
    private final int radius, side, sy;
    private final Sect[] grid;
    private final Object[] colChunk;
    private final int[] colX, colZ;
    private final ArrayList<Sect> live = new ArrayList<>(),
            beSects = new ArrayList<>(),
            transList = new ArrayList<>(),
            animList = new ArrayList<>();
    private final PriorityBlockingQueue<Task> queue = new PriorityBlockingQueue<>();
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final java.util.PriorityQueue<Result> ready =
            new java.util.PriorityQueue<>((a, b) -> Float.compare(a.d2, b.d2));
    private final ArrayDeque<Result> deferred = new ArrayDeque<>();
    private final ArrayList<Sect> retries = new ArrayList<>();
    private final Object[] nine = new Object[9];
    private final ArrayList<Object> scratchBes = new ArrayList<>();
    private final Thread[] workers;
    private volatile boolean running = true;
    private final InitOnce shaderInit = new InitOnce();
    private boolean failLogged;

    /** True once the terrain shaders failed: the caller must let vanilla's chunk renderer run. */
    public boolean failed() {
        return shaderInit.failed();
    }

    private volatile double camX, camY, camZ;
    private double planeX, planeY, planeZ;
    private Arena arena;
    private int camCx = Integer.MIN_VALUE, camCz, scanPos, frame = 8, drawFrame = 8;
    private boolean tuplesDirty = true, gpuReady, gpuDead;
    private volatile boolean gpuDead2;
    private final ArrayList<Sect> holding = new ArrayList<>();
    private static final long HOLD_NS = 250_000_000L;
    private GpuMesher mesher;
    private final int[] gpuFirst = new int[Mesh.BUCKETS], gpuCount = new int[Mesh.BUCKETS];
    private final ArrayList<Sect> batchParents = new ArrayList<>();

    private int cntFailed;
    private int dirtyReason = 2;
    private long reportAt;
    private String lastError = "";

    private int program, vao, cullProg, reduceProg;
    private int sortProg,
            sCamInt = -1,
            sCamFrac = -1,
            sortSectBuf,
            sortIdxBuf,
            sortSectCap,
            sortIdxCap,
            sortFrame = Integer.MIN_VALUE;
    private IntBuffer sortStage = Gpu.ints(4096);
    private int uOpaque, uMV, uProj, uCamInt, uCamFrac, uCutoff, uFogMode, uFogColor, uFog;
    private int cVP, cCamInt, cCamFrac, cScreen, cLevels, cMode, cFrame, cCount, cHz, cFogCull = -1;
    private float fogCullRecorded = -1.0F, fogCull2Now = -1.0F;
    private int fogKeyRecorded = Integer.MIN_VALUE;
    private int rFirst, rSrc, rDst, rDepth;
    private final int[] tupBuf = new int[3], cmdBuf = new int[3], tupCount = new int[3];
    private final int[] cmdCap = new int[3], tupCap = new int[3];
    private final IntBuffer[] tupStage = new IntBuffer[3];
    private boolean compact;
    private int snapsLeft;
    private int countBuf, statsBuf;
    private static final IntBuffer COUNT_ZERO = Gpu.ints(16);
    private static final int COUNT_STRIDE = 256;
    private static final IntBuffer COUNT_ZERO3 = Gpu.ints(3 * COUNT_STRIDE / 4);
    private int originBuf, visA, visB, slotCap, originCap;
    private int occProg,
            occBuf,
            occVao,
            oVP = -1,
            oCamInt = -1,
            oCamFrac = -1,
            oFrame = -1,
            oNear2 = -1,
            cOccOn = -1,
            cNear2 = -1;
    private static final float OCC_NEAR2 = 48.0F * 48.0F;
    private static final int BANDS = 4;
    private static final long SLOW_NS = 4_000_000L;
    private int cOccFrame = -1, cBand = -1, tupBuilt;
    private long occAt, visAt, compactAt, frameAt, frameNs;
    private boolean tuplesNow = true;
    private int occFrame = Integer.MIN_VALUE, originSlots;
    private boolean occGateOn = true;
    private int occN, occIdle;
    private long occSum;
    private int[] slotOrigin = new int[4 * 1024];
    private int slotTop;
    private int[] freeSlotIds = new int[256], freeSlotFrames = new int[256];
    private int freeSlotCount;
    private final ArrayList<Integer> usableSlots = new ArrayList<>();
    private int depthTex, hzTex, texW, texH, hzW, hzH, levels;
    private boolean hzFrame, originsDirty;
    private final float[] vp = new float[16], planes = new float[24];
    private final FloatBuffer f16 = Gpu.floats(16);
    private IntBuffer firsts = Gpu.ints(4096), counts = Gpu.ints(4096);
    private final int[] wh = new int[2];
    private long[] keyBuf = new long[256], drawKeyBuf = new long[256];
    private final int[] tupNew = new int[3];
    private int tupFrame, uploadedFrame, planesFrame;
    private IntBuffer originStage;
    private int[] slotBorn = new int[4 * 1024];
    private int visReads;

    private static final int VIS_ENTRIES = 4;
    private int visRing, visStride, visHead, visTail, visAlloc;
    private static int poolRing, poolAlloc;
    private static IntBuffer poolInts;
    private IntBuffer visInts;
    private final int[] visFrame = new int[VIS_ENTRIES], visSlots = new int[VIS_ENTRIES];
    private final long[] visMark = new long[VIS_ENTRIES], visSync = new long[VIS_ENTRIES];
    private final boolean[] visPending = new boolean[VIS_ENTRIES];
    private int[] visMask = new int[4 * 1024];
    private boolean visOk = true, gpuDrawn;

    public Terrain(Host host, int renderDistance) {
        this.host = host;
        this.radius = Math.max(2, renderDistance);
        this.side = radius * 2 + 3;
        this.sy = host.sectionCount();
        this.grid = new Sect[side * side * sy];
        this.colChunk = new Object[side * side];
        this.colX = new int[side * side];
        this.colZ = new int[side * side];
        Arrays.fill(colX, Integer.MIN_VALUE);
        int n =
                threads > 0
                        ? threads
                        : Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        workers = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int wi = i;
            final Thread t = new Thread(() -> work(wi), "Nyxel-Mesh-" + i);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 2);
            t.start();
            workers[i] = t;
        }
        epoch++;
    }

    private void work(int wi) {
        final Mesh mesh = new Mesh();
        while (running) {
            final Task task;
            try {
                if (wi > 0 && queue.size() < 4) {
                    Thread.sleep(5L);
                    continue;
                }
                task = queue.take();
            } catch (InterruptedException e) {
                return;
            }
            final Job j = (Job) task;
            final Sect s = j.s;
            if (s.dead) {
                host.release(j.snap);
                continue;
            }
            done.add(build(j, mesh));
        }
    }

    private Result build(Job j, Mesh mesh) {
        final Sect s = j.s;
        final Result r = new Result();
        r.s = s;
        r.ver = j.ver;
        r.bes = j.bes;
        r.sx = (float) (j.camX - s.cx * 16);
        r.sy = (float) (j.camY - s.cy * 16);
        r.sz = (float) (j.camZ - s.cz * 16);
        mesh.clear();
        try {
            mesh.gpuAllowed = gpuMesh && !gpuDead2 && !s.noGpu;
            host.build(j.snap, s.cx, s.cy, s.cz, mesh, j.camX, j.camY, j.camZ);
            r.built = mesh.finish(r.sx, r.sy, r.sz);
        } catch (Throwable t) {
            r.failed = t;
        } finally {
            host.release(j.snap);
        }
        return r;
    }

    private int colSlot(int cx, int cz) {
        return Math.floorMod(cx, side) * side + Math.floorMod(cz, side);
    }

    private int gridIndex(int cx, int cy, int cz) {
        return colSlot(cx, cz) * sy + cy;
    }

    private Sect sect(int cx, int cy, int cz, boolean create) {
        final int i = gridIndex(cx, cy, cz);
        Sect s = grid[i];
        if (s != null && (s.cx != cx || s.cz != cz)) {
            kill(s);
            grid[i] = s = null;
        }
        if (s == null && create) {
            grid[i] = s = new Sect(cx, cy, cz);
        }
        return s;
    }

    private Sect peek(int cx, int cy, int cz) {
        if (cy < 0 || cy >= sy) {
            return null;
        }
        final Sect s = grid[gridIndex(cx, cy, cz)];
        return s != null && s.cx == cx && s.cz == cz && !s.dead ? s : null;
    }

    private void kill(Sect s) {
        s.dead = true;
        s.ver++;
        release(s);
    }

    private void releaseTwin(Sect s) {
        final Sect t = s.twin;
        if (t != null) {
            s.twin = null;
            batchParents.remove(s);
            release(t);
        }
    }

    private void release(Sect s) {
        final boolean hadTwin = s.twin != null;
        releaseTwin(s);
        if (s.held) {
            s.held = false;
            holding.remove(s);
        }
        if (s.page >= 0) {
            arena.release(s.page, s.quads);
            s.page = -1;
            s.quads = 0;
            removeLive(s);
            Tap.section(s.cx * 16, s.cy * 16, s.cz * 16, true);
            epoch++;
            tuplesDirty = true;
        } else if (hadTwin) {
            Tap.section(s.cx * 16, s.cy * 16, s.cz * 16, true);
            epoch++;
            tuplesDirty = true;
        }
        if (s.slot >= 0) {
            freeSlot(s.slot);
            s.slot = -1;
        }
        removeAnim(s);
        if (s.transAt >= 0) {
            removeTrans(s);
        }
        s.first = s.count = null;
        if (s.beAt >= 0) {
            removeBe(s);
        }
        s.blockEntities = null;
        s.state = PLAIN;
    }

    private void freeSlot(int slot) {
        if (freeSlotCount == freeSlotIds.length) {
            freeSlotIds = Arrays.copyOf(freeSlotIds, freeSlotCount * 2);
            freeSlotFrames = Arrays.copyOf(freeSlotFrames, freeSlotCount * 2);
        }
        freeSlotIds[freeSlotCount] = slot;
        freeSlotFrames[freeSlotCount++] = frame;
    }

    private void removeLive(Sect s) {
        final int i = s.liveAt;
        if (i < 0) return;
        liveVer++;
        final Sect last = live.remove(live.size() - 1);
        if (last != s) {
            live.set(i, last);
            last.liveAt = i;
        }
        s.liveAt = -1;
    }

    private void removeBe(Sect s) {
        final int i = s.beAt;
        final Sect last = beSects.remove(beSects.size() - 1);
        if (last != s) {
            beSects.set(i, last);
            last.beAt = i;
        }
        s.beAt = -1;
    }

    private void removeAnim(Sect s) {
        final int i = s.animAt;
        if (i < 0) {
            return;
        }
        final Sect last = animList.remove(animList.size() - 1);
        if (last != s) {
            animList.set(i, last);
            last.animAt = i;
        }
        s.animAt = -1;
        s.animMask = 0;
    }

    private void animStep(boolean atlasBound) {
        boolean water = false, lava = false;
        for (int i = 0, m = animList.size(); i < m && !(water && lava); i++) {
            final Sect s = animList.get(i);
            if ((s.animMask & ((water ? 0 : AnimVis.WATER) | (lava ? 0 : AnimVis.LAVA))) == 0) {
                continue;
            }
            if (!box(
                            (float) (s.cx * 16 - planeX),
                            (float) (s.cy * 16 - planeY),
                            (float) (s.cz * 16 - planeZ))
                    || !seenNear(s)) {
                continue;
            }
            water |= (s.animMask & AnimVis.WATER) != 0;
            lava |= (s.animMask & AnimVis.LAVA) != 0;
        }
        AnimVis.frame(water, lava, atlasBound);
    }

    private void removeTrans(Sect s) {
        final int i = s.transAt;
        transVer++;
        final Sect last = transList.remove(transList.size() - 1);
        if (last != s) {
            transList.set(i, last);
            last.transAt = i;
        }
        s.transAt = -1;
    }

    private float prio(int cx, int cy, int cz) {
        final double dx = cx * 16 + 8 - camX, dy = cy * 16 + 8 - camY, dz = cz * 16 + 8 - camZ;
        float d2 = (float) (dx * dx + dy * dy + dz * dz);
        if (d2 > 48.0F * 48.0F && dx * -Tap.MODEL_VIEW[2] + dz * -Tap.MODEL_VIEW[10] < 0.0) {
            d2 *= 3.0F;
        }
        return d2;
    }

    private boolean neighboursReady(int cx, int cz) {
        final long r2 = (long) (radius + 1) * (radius + 1);
        for (int d = 0; d < 4; d++) {
            final int nx = cx + (d == 0 ? 1 : d == 1 ? -1 : 0),
                    nz = cz + (d == 2 ? 1 : d == 3 ? -1 : 0);
            if ((long) (nx - camCx) * (nx - camCx) + (long) (nz - camCz) * (nz - camCz) > r2) {
                continue;
            }
            final int ns = colSlot(nx, nz);
            if (colX[ns] != nx || colZ[ns] != nz || colChunk[ns] == null) {
                return false;
            }
        }
        return true;
    }

    private Object chunkAt(int cx, int cz) {
        final int cs = colSlot(cx, cz);
        if (colX[cs] == cx && colZ[cs] == cz && colChunk[cs] != null) {
            return colChunk[cs];
        }
        return host.chunk(cx, cz);
    }

    private long scanNs;
    private final ArrayList<Sect> snapWait = new ArrayList<>();
    private long[] snapKey = new long[256];
    private static final long SNAP_NS = 1_500_000L;

    private void wantBuild(Sect s) {
        synchronized (snapWait) {
            if (!s.snapPending) {
                s.snapPending = true;
                snapWait.add(s);
            }
        }
    }

    private long lastDrainNs;

    private void drainSnaps() {
        final long t0 = System.nanoTime();
        if (t0 - lastDrainNs < 1_500_000L) {
            return;
        }
        lastDrainNs = t0;
        final int n;
        synchronized (snapWait) {
            snapWait.removeIf(java.util.Objects::isNull);
            n = snapWait.size();
        }
        if (n == 0) {
            return;
        }
        if (snapKey.length < n) {
            snapKey = new long[Integer.highestOneBit(n) << 1];
        }
        for (int i = 0; i < n; i++) {
            final Sect s = snapWait.get(i);
            snapKey[i] = (long) Float.floatToIntBits(prio(s.cx, s.cy, s.cz)) << 32 | i;
        }
        Arrays.sort(snapKey, 0, n);
        final long start = System.nanoTime();
        int taken = 0;
        int w = 0;
        try {
            for (int k = 0; k < n; k++) {
                if (taken >= 4 && System.nanoTime() - start > SNAP_NS) {
                    break;
                }
                final int at = (int) snapKey[k];
                final Sect s;
                synchronized (snapWait) {
                    s = snapWait.get(at);
                    snapWait.set(at, null);
                }
                if (!s.snapPending) {
                    continue;
                }
                s.snapPending = false;
                taken++;
                if (!s.dead && s.state == QUEUED) {
                    queueBuild(s, prio(s.cx, s.cy, s.cz));
                }
            }
        } finally {
            synchronized (snapWait) {
                final int sz = snapWait.size();
                for (int i = 0; i < sz; i++) {
                    final Sect s = snapWait.get(i);
                    if (s != null) {
                        snapWait.set(w++, s);
                    }
                }
                for (int i = sz - 1; i >= w; i--) {
                    snapWait.remove(i);
                }
                snapsLeft = w;
            }
        }
    }

    private void queueBuild(Sect s, float prio) {
        final Job j = makeJob(s, prio);
        if (j != null) {
            queue.add(j);
        }
    }

    private Job makeJob(Sect s, float prio) {
        try {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    nine[(dz + 1) * 3 + dx + 1] = chunkAt(s.cx + dx, s.cz + dz);
                }
            }
            scratchBes.clear();
            final boolean scan = !s.beFree;
            final Object snap = host.snapshot(nine, s.cx, s.cy, s.cz, scan, scratchBes);
            Arrays.fill(nine, null);
            if (scan) {
                s.beFree = host.blockEntityBlocks(snap) == 0;
            }
            return new Job(
                    s,
                    snap,
                    scratchBes.isEmpty() ? null : new ArrayList<>(scratchBes),
                    prio,
                    camX,
                    camY,
                    camZ);
        } catch (Throwable t) {
            Arrays.fill(nine, null);
            buildFailed(s, t);
            return null;
        }
    }

    private void releaseHeld() {
        if (holding.isEmpty()) {
            return;
        }
        final long now = System.nanoTime();
        for (int i = holding.size() - 1; i >= 0; i--) {
            final Sect s = holding.get(i);
            if (!s.dead && now < s.holdUntil && !neighboursReady(s.cx, s.cz)) {
                continue;
            }
            holding.remove(i);
            s.held = false;
            if (s.dead) {
                continue;
            }
            final int cs = colSlot(s.cx, s.cz);
            if (colChunk[cs] != null && colX[cs] == s.cx && colZ[cs] == s.cz) {
                wantBuild(s);
            } else {
                s.state = PLAIN;
            }
        }
    }

    private void dirty(int cx, int cy, int cz) {
        dirty(cx, cy, cz, false, false);
    }

    private void dirty(int cx, int cy, int cz, boolean arrival, boolean blocks) {
        final int cs = colSlot(cx, cz);
        if (colX[cs] != cx || colZ[cs] != cz) {
            return;
        }
        final Object chunk = colChunk[cs];
        if (chunk == null || cy < 0 || cy >= sy) {
            return;
        }
        final boolean empty = host.empty(chunk, cy);
        final Sect s = sect(cx, cy, cz, !empty);
        if (s == null) {
            return;
        }
        if (empty) {
            if (s.state != PLAIN) {
                release(s);
                s.ver++;
            }
            return;
        }
        if (arrival || blocks) {
            s.beFree = false;
        }
        s.ver++;
        if (s.state != QUEUED) {
            s.state = QUEUED;
            final int near = Math.max(Math.abs(cx - camCx), Math.abs(cz - camCz));
            if (arrival && near > 2 && !neighboursReady(cx, cz)) {
                s.held = true;
                s.holdUntil = System.nanoTime() + HOLD_NS;
                holding.add(s);
            } else {
                wantBuild(s);
            }
        }
    }

    private void dirtyNeighbour(int cx, int cy, int cz) {
        final Sect s = peek(cx, cy, cz);
        if (s != null && s.state != PLAIN && !s.held) {
            dirty(cx, cy, cz);
        }
    }

    public void markDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        final boolean urgent =
                (!dev.apex.misc.LightEngine.notifyingNow)
                        && camCx != Integer.MIN_VALUE
                        && maxX - minX <= 3
                        && maxY - minY <= 3
                        && maxZ - minZ <= 3
                        && sq((float) ((minX + maxX) * 0.5 - camX))
                                        + sq((float) ((minY + maxY) * 0.5 - camY))
                                        + sq((float) ((minZ + maxZ) * 0.5 - camZ))
                                <= URGENT_DIST * URGENT_DIST;
        final int pad = urgent ? 2 : 1;
        dirtyReason = dev.apex.misc.LightEngine.notifyingNow ? 1 : 0;
        try {
            markDirty0(minX, minY, minZ, maxX, maxY, maxZ, pad, urgent);
        } finally {
            dirtyReason = 2;
        }
    }

    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet lightSeen =
            new it.unimi.dsi.fastutil.longs.LongOpenHashSet(1024);
    private int lightFrame = Integer.MIN_VALUE;

    private void markDirty0(
            int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int pad, boolean urgent) {
        final int x0 = (minX - pad) >> 4,
                x1 = (maxX + pad) >> 4,
                z0 = (minZ - pad) >> 4,
                z1 = (maxZ + pad) >> 4;
        final int y0 = Math.max(0, (minY - pad) >> 4), y1 = Math.min(sy - 1, (maxY + pad) >> 4);
        final boolean light = dirtyReason == 1;
        if (light && lightFrame != frame) {
            lightFrame = frame;
            lightSeen.clear();
        }
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    if (light
                            && !lightSeen.add(
                                    ((long) x & 0x3FFFFFFL) << 38
                                            | ((long) z & 0x3FFFFFFL) << 12
                                            | y)) {
                        continue;
                    }
                    dirty(x, y, z, false, true);
                    if (urgent) {
                        final Sect s = peek(x, y, z);
                        if (s != null) {
                            synchronized (urgentList) {
                                if (!s.urgentListed) {
                                    s.urgentListed = true;
                                    urgentList.add(s);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static final int URGENT_DIST = 12;
    private static final long URGENT_NS = 2_000_000L;
    private static final int URGENT_MAX = 4;
    private final Mesh urgentMesh = new Mesh();
    private final ArrayList<Sect> urgentList = new ArrayList<>();
    private int urgentFrame, urgentCount;
    private long urgentSpent;

    private void rebuildNow(Sect s) {
        if (s.dead || s.state != QUEUED || s.held || !s.snapPending) {
            return;
        }
        if (urgentFrame != frame) {
            urgentFrame = frame;
            urgentCount = 0;
            urgentSpent = 0L;
        }
        if (urgentCount >= URGENT_MAX || urgentSpent >= URGENT_NS) {
            return;
        }
        final long t0 = System.nanoTime();
        final Job j = makeJob(s, 0f);
        if (j != null) {
            s.snapPending = false;
            final Result r = build(j, urgentMesh);
            r.urgent = true;
            deferred.addFirst(r);
            urgentCount++;
        }
        urgentSpent += System.nanoTime() - t0;
    }

    public void rebuild(int cx, int cy, int cz) {
        dirty(cx, cy, cz);
    }

    private void buildFailed(Sect s, Throwable t) {
        cntFailed++;
        lastError = t.toString();
        s.fails++;
        if (!s.failLogged) {
            s.failLogged = true;
            dev.apex.Apex.LOG.warn(
                    "terrain: section ({},{},{}) failed to mesh: {}; its old mesh stays and it is tried again",
                    s.cx,
                    s.cy,
                    s.cz,
                    lastError);
        }
        s.state = s.page >= 0 ? READY : PLAIN;
        if (s.fails >= 8) {
            s.noGpu = true;
        }
        s.retryAt = frame + Math.min(120, 4 << Math.min(5, s.fails - 1));
        if (!s.retrying) {
            s.retrying = true;
            retries.add(s);
        }
    }

    private void runRetries() {
        for (int i = retries.size() - 1; i >= 0; i--) {
            final Sect s = retries.get(i);
            if (!s.dead && frame < s.retryAt) {
                continue;
            }
            retries.remove(i);
            s.retrying = false;
            if (s.dead || s.state == QUEUED) {
                continue;
            }
            final int cs = colSlot(s.cx, s.cz);
            if (colChunk[cs] != null
                    && colX[cs] == s.cx
                    && colZ[cs] == s.cz
                    && !host.empty(colChunk[cs], s.cy)) {
                s.ver++;
                s.state = QUEUED;
                wantBuild(s);
            }
        }
    }

    public void frame(double x, double y, double z) {
        camX = x;
        camY = y;
        camZ = z;
        frame++;
        final long at = System.nanoTime();
        frameNs = at - frameAt;
        frameAt = at;
        timerFrame();
        pathTune();
        if (arena == null) {
            final long cap =
                    Math.min(1L << 30, Math.max(64L << 20, (long) radius * radius * 3L << 20));
            arena = new Arena(Math.min(cap, 128L << 20), 1L << 30);
        }
        arena.tick(frame);
        compactStep();
        pollVisibility();
        final int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        final boolean moved = cx != camCx || cz != camCz;
        camCx = cx;
        camCz = cz;
        final int total = side * side;
        int from = 0, to = total;
        if (!moved) {
            final long scanNow = System.nanoTime();
            if (scanNow - scanNs < 4_000_000L) {
                from = to = 0;
            } else {
                scanNs = scanNow;
                final int slice = Math.max(64, total / (frameNs < SLOW_NS ? 16 : 4));
                from = scanPos;
                to = Math.min(total, from + slice);
                scanPos = to >= total ? 0 : to;
            }
        } else {
            scanPos = 0;
        }
        final int half = radius + 1;
        final long r2 = (long) (radius + 1) * (radius + 1);
        for (int i = from; i < to; i++) {
            final int wx = cx - half + i / side, wz = cz - half + i % side;
            final int cs = colSlot(wx, wz);
            final boolean inside =
                    (long) (wx - cx) * (wx - cx) + (long) (wz - cz) * (wz - cz) <= r2;
            if (colX[cs] != wx || colZ[cs] != wz) {
                dropColumn(cs);
                colX[cs] = wx;
                colZ[cs] = wz;
            }
            final Object chunk = inside ? host.chunk(wx, wz) : null;
            if (chunk != colChunk[cs]) {
                colChunk[cs] = chunk;
                if (chunk == null) {
                    dropSections(cs);
                } else {
                    for (int yy = 0; yy < sy; yy++) {
                        dirty(wx, yy, wz, true, false);
                    }
                    for (int d = 0; d < 4; d++) {
                        final int nx = wx + (d == 0 ? 1 : d == 1 ? -1 : 0),
                                nz = wz + (d == 2 ? 1 : d == 3 ? -1 : 0);
                        for (int yy = 0; yy < sy; yy++) {
                            dirtyNeighbour(nx, yy, nz);
                        }
                    }
                }
            }
        }
        releaseHeld();
        runRetries();
        drainSnaps();
        for (int i = freeSlotCount - 1; i >= 0; i--) {
            if (frame - freeSlotFrames[i] > 5) {
                usableSlots.add(freeSlotIds[i]);
                freeSlotCount--;
                freeSlotIds[i] = freeSlotIds[freeSlotCount];
                freeSlotFrames[i] = freeSlotFrames[freeSlotCount];
            }
        }
        flood();
        report();
    }

    private void dropColumn(int cs) {
        dropSections(cs);
        colChunk[cs] = null;
    }

    private void dropSections(int cs) {
        for (int y = 0; y < sy; y++) {
            final Sect s = grid[cs * sy + y];
            if (s != null) {
                kill(s);
                grid[cs * sy + y] = null;
            }
        }
    }

    private void report() {
        final long now = System.nanoTime();
        if (now - reportAt < 10_000_000_000L) {
            return;
        }
        if (reportAt != 0L && cntFailed > 0) {
            dev.apex.Apex.LOG.warn(
                    "terrain: {} section builds failed in the last 10 s (each is retried); the last: {}",
                    cntFailed,
                    lastError);
        }
        cntFailed = 0;
        reportAt = now;
    }

    private long preFrameAt = Long.MIN_VALUE;

    public void preFrame() {
        if (arena == null || preFrameAt == frame) {
            return;
        }
        upload();
        preFrameAt = frame;
    }

    private void upload() {
        final long start = System.nanoTime();
        final Sect[] urgent;
        synchronized (urgentList) {
            urgent = urgentList.isEmpty() ? null : urgentList.toArray(new Sect[0]);
            for (int i = 0; urgent != null && i < urgent.length; i++) {
                urgent[i].urgentListed = false;
            }
            urgentList.clear();
        }
        for (int i = 0; urgent != null && i < urgent.length; i++) {
            rebuildNow(urgent[i]);
        }
        final long allowed = uploadLate.getAsBoolean() ? 0L : uploadBudget.getAsLong();
        boolean full = false;
        int passInstalls = 0;
        Result r;
        while (!full) {
            for (Result x; (x = done.poll()) != null; ) {
                x.d2 =
                        sq((float) (x.s.cx * 16 + 8 - camX))
                                + sq((float) (x.s.cy * 16 + 8 - camY))
                                + sq((float) (x.s.cz * 16 + 8 - camZ));
                ready.add(x);
            }
            final boolean again = (r = deferred.pollFirst()) != null;
            if (!again && (r = ready.poll()) == null) {
                break;
            }
            if (!install(r)) {
                deferred.addFirst(r);
                full = true;
                break;
            }
            dev.apex.misc.Quiet.terrainSeq++;
            tuplesNow |= r.urgent;
            if (!r.urgent
                    && (++passInstalls >= MAX_INSTALL_COPIES
                            || System.nanoTime() - start > allowed)) {
                break;
            }
        }
        if (mesher != null) {
            flushMesher();
            mesher.barrier();
        }
        arena.flushCopies();
        if (arena.staging() != null) {
            arena.staging().flush();
        }
        uploadSpent.accept(System.nanoTime() - start);
    }

    private void flushMesher() {
        if (mesher == null || mesher.queued() == 0) {
            return;
        }
        try {
            mesher.flush(arena);
            batchParents.clear();
        } catch (Throwable t) {
            gpuDead2 = true;
            dev.apex.Apex.LOG.warn(
                    "terrain: GPU meshing failed and is switched off ({}); building cubes on the CPU",
                    t.toString());
            for (int i = batchParents.size() - 1; i >= 0; i--) {
                final Sect parent = batchParents.get(i);
                releaseTwin(parent);
                parent.noGpu = true;
                final int cs = colSlot(parent.cx, parent.cz);
                if (!parent.dead
                        && colChunk[cs] != null
                        && colX[cs] == parent.cx
                        && colZ[cs] == parent.cz) {
                    parent.ver++;
                    parent.state = QUEUED;
                    queueBuild(parent, 0.0F);
                }
            }
            batchParents.clear();
        }
    }

    private boolean install(Result r) {
        final Sect s = r.s;
        if (s.dead) {
            return true;
        }
        if (r.ver < s.shownVer) {
            return true;
        }
        final boolean stale = s.ver != r.ver;
        if (r.failed != null) {
            if (stale) {
                requeue(s);
                return true;
            }
            buildFailed(s, r.failed);
            return true;
        }
        final Mesh.Built b = r.built;
        int page = -1;
        if (b.quads > 0) {
            page = arena.alloc(b.quads);
            if (page >= 0
                    && !arena.write(page, b.words, b.quads, s.cx * 16, s.cy * 16, s.cz * 16)) {
                arena.discard(page, b.quads);
                return false;
            }
        }
        Sect newTwin = null;
        if (b.gpuQuads > 0) {
            final int code = addTwin(s, b);
            if (code == TWIN_FULL) {
                if (page >= 0) {
                    arena.abandonWritten(page, b.quads);
                }
                return false;
            }
            if (code != TWIN_OK) {
                if (page >= 0) {
                    arena.abandonWritten(page, b.quads);
                }
                s.noGpu = true;
                requeue(s);
                return true;
            }
            newTwin = lastTwin;
        }
        final boolean hadMesh = s.page >= 0 || s.twin != null;
        releaseTwin(s);
        final int keepSlot = s.slot;
        if (s.page >= 0) {
            arena.release(s.page, s.quads);
            s.page = -1;
            s.quads = 0;
            removeLive(s);
            tuplesDirty = true;
        }
        if (s.beAt >= 0) {
            removeBe(s);
        }
        removeAnim(s);
        if (s.transAt >= 0) {
            removeTrans(s);
        }
        if (s.conn != b.conn) {
            if ((b.conn & ~s.conn) != 0) {
                floodOpened(s);
            } else {
                floodLazy = true;
            }
            s.conn = b.conn;
        }
        s.blockEntities = r.bes == null || r.bes.isEmpty() ? null : r.bes;
        if (s.blockEntities != null) {
            s.beAt = beSects.size();
            beSects.add(s);
        }
        if (b.animMask != 0 && page >= 0) {
            s.animMask = b.animMask;
            s.animAt = animList.size();
            animList.add(s);
        }
        s.state = EMPTY;
        s.gen++;
        s.fails = 0;
        s.failLogged = false;
        if (page >= 0) {
            s.page = page;
            s.quads = b.quads;
            s.first = b.first;
            s.count = b.count;
            s.transCount = b.transCount;
            s.transSheet = b.transSheet;
            s.solid = false;
            for (int f = 0; f < 7; f++) {
                s.solid |= b.count[f] > 0;
            }
            s.liveAt = live.size();
            liveVer++;
            live.add(s);
            if (s.transCount > 0) {
                s.transAt = transList.size();
                transVer++;
                transList.add(s);
            }
            if (s.slot < 0) {
                s.slot = newSlot(s);
            }
            s.state = READY;
            tuplesDirty = true;
            epoch++;
        }
        if (s.state == EMPTY && keepSlot >= 0 && s.page < 0 && s.slot >= 0) {
            freeSlot(s.slot);
            s.slot = -1;
        }
        if (newTwin != null) {
            s.twin = newTwin;
            batchParents.add(s);
            tuplesDirty = true;
            epoch++;
        }
        if (page >= 0 || newTwin != null) {
            Tap.section(s.cx * 16, s.cy * 16, s.cz * 16, false);
        } else if (hadMesh) {
            Tap.section(s.cx * 16, s.cy * 16, s.cz * 16, true);
            epoch++;
        }
        s.shownVer = r.ver;
        if (stale) {
            s.state = QUEUED;
            wantBuild(s);
        }
        return true;
    }

    private void requeue(Sect s) {
        final int cs = colSlot(s.cx, s.cz);
        if (colChunk[cs] != null
                && colX[cs] == s.cx
                && colZ[cs] == s.cz
                && !host.empty(colChunk[cs], s.cy)) {
            s.state = QUEUED;
            queueBuild(s, 0.0F);
        } else {
            s.state = s.page >= 0 ? READY : PLAIN;
        }
    }

    private static final int TWIN_OK = 0, TWIN_FULL = 1, TWIN_NO = 2;
    private Sect lastTwin;

    private int addTwin(Sect s, Mesh.Built b) {
        lastTwin = null;
        if (!gpuMesh || gpuDead2) {
            return TWIN_NO;
        }
        try {
            if (mesher == null) {
                mesher = new GpuMesher(arena);
            }
            if ((long) arena.usedPages() * Arena.PAGE_BYTES > arena.maxBytes() / 10 * 6) {
                return TWIN_NO;
            }
            if (!mesher.room()) {
                return TWIN_FULL;
            }
            final int page = arena.alloc(b.gpuQuads);
            if (page < 0) {
                return TWIN_NO;
            }
            final int[] first = gpuFirst, count = gpuCount;
            int at = 0;
            for (int f = 0; f < 6; f++) {
                first[f] = at;
                count[f] = b.gpuFaces[f];
                at += count[f];
            }
            if (!mesher.add(page, b.gpuCells, first, count, b.gpuAo, b.gpuMerge)) {
                arena.discard(page, b.gpuQuads);
                return TWIN_FULL;
            }
            arena.pages(page, b.gpuQuads, s.cx * 16, s.cy * 16, s.cz * 16);
            final Sect t = new Sect(s.cx, s.cy, s.cz);
            t.page = page;
            t.quads = b.gpuQuads;
            t.first = first.clone();
            t.count = count.clone();
            t.solid = true;
            t.liveAt = live.size();
            liveVer++;
            live.add(t);
            t.slot = newSlot(t);
            t.state = READY;
            lastTwin = t;
            return TWIN_OK;
        } catch (Throwable t) {
            gpuDead2 = true;
            dev.apex.Apex.LOG.warn(
                    "terrain: GPU meshing failed and is switched off ({}); building cubes on the CPU",
                    t.toString());
            return TWIN_NO;
        }
    }

    private static final int MAX_INSTALL_COPIES = 36;

    private int newSlot(Sect s) {
        final int id;
        if (!usableSlots.isEmpty()) {
            id = usableSlots.remove(usableSlots.size() - 1);
        } else {
            id = slotTop++;
        }
        if ((id + 1) * 4 > slotOrigin.length) {
            slotOrigin = Arrays.copyOf(slotOrigin, slotOrigin.length * 2);
        }
        if (id >= visMask.length) {
            visMask = Arrays.copyOf(visMask, visMask.length * 2);
            slotBorn = Arrays.copyOf(slotBorn, visMask.length);
        }
        visMask[id] = 7;
        slotBorn[id] = frame;
        slotOrigin[id * 4] = s.cx * 16;
        slotOrigin[id * 4 + 1] = s.cy * 16;
        slotOrigin[id * 4 + 2] = s.cz * 16;
        originsDirty = true;
        return id;
    }

    public void draw(int layer, double x, double y, double z, FloatBuffer mv, FloatBuffer proj) {
        final GpuTimer t = timing ? timer : null;
        if (t != null) {
            t.mark();
        }
        draw0(layer, x, y, z, mv, proj);
        if (t != null) {
            t.mark();
        }
    }

    private void draw0(int layer, double x, double y, double z, FloatBuffer mv, FloatBuffer proj) {
        if (arena == null) {
            return;
        }
        if (layer == Mesh.SOLID) {
            if (preFrameAt != frame - 1) {
                upload();
            }
            drawFrame = frame;
            hzFrame = false;
            gpuDrawn = false;
            Tap.camera(x, y, z, mv, proj);
            fogCullRecorded = fogCullFromState();
            fogKeyRecorded = fogKey();
            if (preCamFrame != drawFrame) {
                fogCull2Now = fogKeyRecorded == Integer.MIN_VALUE ? -1.0F : fogCullRecorded;
            }
        }
        if (live.isEmpty()) {
            return;
        }
        if (program == 0 && !shaderInit.tryRun(this::init)) {
            if (shaderInit.failed() && !failLogged) {
                failLogged = true;
                dev.apex.Apex.LOG.error(
                        "terrain: shaders failed, vanilla chunk renderer takes over",
                        shaderInit.cause());
            }
            return;
        }
        multiply(proj, mv, vp);
        extractPlanes(vp);
        planeX = x;
        planeY = y;
        planeZ = z;
        planesFrame = drawFrame;
        if (layer == Mesh.SOLID) {
            animStep(
                    dev.apex.misc.LegionState.tex0
                            == Minecraft.getInstance().getBlocksAtlas().getGlId());
        }
        final int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        final float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
        choose(layer);
        GL20.glUseProgram(program);
        GL30.glBindVertexArray(vao);
        arena.bind();
        final Un u = un(program);
        if (u.mat(0, mv)) {
            GL20.glUniformMatrix4(uMV, false, mv);
        }
        if (u.mat(1, proj)) {
            GL20.glUniformMatrix4(uProj, false, proj);
        }
        if (u.ix != ix || u.iy != iy || u.iz != iz || !u.have) {
            GL20.glUniform3i(uCamInt, ix, iy, iz);
            u.ix = ix;
            u.iy = iy;
            u.iz = iz;
        }
        if (u.fx != fx || u.fy != fy || u.fz != fz || !u.have) {
            GL20.glUniform3f(uCamFrac, fx, fy, fz);
            u.fx = fx;
            u.fy = fy;
            u.fz = fz;
        }
        final int opaque = layer == Mesh.TRANSLUCENT ? 0 : 1,
                idx = indexed && layer != Mesh.TRANSLUCENT ? 1 : 0,
                nomip = layer == Mesh.CUTOUT ? 1 : 0,
                plain = 0;
        final float cutoff = layer == Mesh.SOLID ? 0.0F : layer == Mesh.TRANSLUCENT ? 0.004F : 0.1F;
        if (!u.have || u.opaque != opaque) {
            GL20.glUniform1i(uOpaque, opaque);
            u.opaque = opaque;
        }
        GL20.glUniform1i(uIndexed, idx);
        if (!u.have || u.nomip != nomip) {
            GL20.glUniform1i(uNoMip, nomip);
            u.nomip = nomip;
        }
        if (!u.have || u.plain != plain) {
            GL20.glUniform1i(uPlain, plain);
            u.plain = plain;
        }
        if (!u.have || u.cutoff != cutoff) {
            GL20.glUniform1f(uCutoff, cutoff);
            u.cutoff = cutoff;
        }
        final boolean fog = Fog.fogEnabled();
        final int mode = fog ? Fog.fogMode() : 0;
        final int fmode = mode == 9729 ? 1 : mode == 2048 ? 2 : mode == 2049 ? 3 : 0;
        if (!u.have || u.fmode != fmode) {
            GL20.glUniform1i(uFogMode, fmode);
            u.fmode = fmode;
        }
        if (!u.have || u.fr != Fog.red || u.fg != Fog.green || u.fb != Fog.blue) {
            GL20.glUniform4f(uFogColor, Fog.red, Fog.green, Fog.blue, 1.0F);
            u.fr = Fog.red;
            u.fg = Fog.green;
            u.fb = Fog.blue;
        }
        final float fs = Fog.terrainStart(), fe = Fog.terrainEnd(), fd = Fog.fogDensity();
        if (!u.have || u.fs != fs || u.fe != fe || u.fd != fd) {
            GL20.glUniform3f(uFog, fs, fe, fd);
            u.fs = fs;
            u.fe = fe;
            u.fd = fd;
        }
        u.have = true;
        boolean drawn = false;
        if (layer != Mesh.TRANSLUCENT && !pathCpu && gpuReady && !gpuDead) {
            try {
                drawGpu(layer, ix, iy, iz, fx, fy, fz);
                drawn = true;
            } catch (Throwable t) {
                gpuDead = true;
                dev.apex.Apex.LOG.warn(
                        "terrain: GPU culling failed and is switched off ({}); drawing with the CPU path",
                        t.toString());
                GL30.glBindVertexArray(vao);
            }
        }
        if (drawn && layer == Mesh.CUTOUT) {
            occlusionTest(ix, iy, iz, fx, fy, fz);
        }
        if (!drawn) {
            if (!(layer == Mesh.TRANSLUCENT && drawSorted(ix, iy, iz, fx, fy, fz))) {
                if (layer == Mesh.TRANSLUCENT) {
                    drawTranslucent(x, y, z, mv, proj, ix, iy, iz, fx, fy, fz, fmode);
                } else {
                    drawCpu(layer, x, y, z);
                }
            }
        }
        GL30.glBindVertexArray(0);
        GL20.glUseProgram(0);
        GL13.glActiveTexture(33984);
    }

    private static final class Un {
        final int prog;
        boolean have;
        int ix, iy, iz, opaque, nomip, plain, fmode;
        float fx = Float.NaN, fy, fz, cutoff, fr, fg, fb, fs, fe, fd;
        final float[][] m = new float[2][16];
        final boolean[] mHave = new boolean[2];

        Un(int prog) {
            this.prog = prog;
        }

        boolean mat(int i, FloatBuffer b) {
            final float[] c = m[i];
            boolean same = mHave[i];
            final int p = b.position();
            for (int k = 0; k < 16; k++) {
                final float v = b.get(p + k);
                if (same && v != c[k]) {
                    same = false;
                }
                c[k] = v;
            }
            mHave[i] = true;
            return !same;
        }
    }

    private Un unA, unB;

    private Un un(int prog) {
        if (unA != null && unA.prog == prog) {
            return unA;
        }
        if (unB != null && unB.prog == prog) {
            return unB;
        }
        final Un n = new Un(prog);
        if (unA == null) {
            unA = n;
        } else {
            unB = n;
        }
        return n;
    }

    private final int[] progCut = new int[13], progSolid = new int[13];
    private int uPlain = -1;
    private int uNoMip = -1, noMipVbo;
    private boolean mergeCutout;
    private boolean indexed, cpuIndexed = true;
    private int uIndexed = -1, cmdStride = 16, tupMaxQuads;
    private IntBuffer bases = Gpu.ints(4096);

    private static void link(int[] p, String name, String frag) {
        link(p, name, Shaders.VERTEX, frag);
    }

    private static void link(int[] p, String name, String vert, String frag) {
        final int prog = Gpu.program(name, vert, frag, null);
        GL20.glUseProgram(prog);
        GL20.glUniform1i(GL20.glGetUniformLocation(prog, "uAtlas"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(prog, "uLight"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(prog, "uVerts"), 2);
        GL20.glUniform1i(GL20.glGetUniformLocation(prog, "uPages"), 3);
        GL20.glUseProgram(0);
        p[0] = prog;
        final String[] names = {
            "uMV",
            "uProj",
            "uCamInt",
            "uCamFrac",
            "uCutoff",
            "uFogMode",
            "uFogColor",
            "uFog",
            "uOpaque",
            "uIndexed",
            "uNoMip",
            "uPlain"
        };
        for (int i = 0; i < names.length; i++) {
            p[i + 1] = GL20.glGetUniformLocation(prog, names[i]);
        }
    }

    private void choose(int layer) {
        final int[] p = layer == Mesh.SOLID ? progSolid : (progCut);
        program = p[0];
        uMV = p[1];
        uProj = p[2];
        uCamInt = p[3];
        uCamFrac = p[4];
        uCutoff = p[5];
        uFogMode = p[6];
        uFogColor = p[7];
        uFog = p[8];
        uOpaque = p[9];
        uIndexed = p[10];
        uNoMip = p[11];
        uPlain = p[12];
    }

    private void init() {
        link(progCut, "terrain", Shaders.FRAGMENT);
        try {
            link(progSolid, "terrain-solid", Shaders.FRAGMENT_SOLID);
        } catch (Throwable t) {
            System.arraycopy(progCut, 0, progSolid, 0, progCut.length);
            dev.apex.Apex.LOG.warn(
                    "terrain: the solid-layer program did not build ({}); all layers use the cutout one",
                    t.toString());
        }
        choose(Mesh.CUTOUT_MIPPED);
        vao = GL30.glGenVertexArrays();
        try {
            GL30.glBindVertexArray(vao);
            noMipVbo = GL15.glGenBuffers();
            GL15.glBindBuffer(Gpu.ARRAY, noMipVbo);
            final FloatBuffer nm = org.lwjgl.BufferUtils.createFloatBuffer(2);
            nm.put(0.0F).put(1.0F).flip();
            GL15.glBufferData(Gpu.ARRAY, nm, 35044);
            GL20.glVertexAttribPointer(0, 1, GL11.GL_FLOAT, false, 0, 0L);
            org.lwjgl.opengl.GL33.glVertexAttribDivisor(0, 1);
            GL20.glEnableVertexAttribArray(0);
            GL15.glBindBuffer(Gpu.ARRAY, 0);
            GL30.glBindVertexArray(0);
            mergeCutout = true;
        } catch (Throwable t) {
            mergeCutout = false;
            GL30.glBindVertexArray(0);
            dev.apex.Apex.LOG.warn("terrain: the cutout layers stay two passes ({})", t.toString());
        }
        try {
            indexed = Indexed.available() && org.lwjgl.opengl.GLContext.getCapabilities().OpenGL32;
            if (indexed) {
                GL30.glBindVertexArray(vao);
                Indexed.ensure(65536);
                Indexed.bind();
                GL30.glBindVertexArray(0);
            }
        } catch (Throwable t) {
            indexed = false;
            dev.apex.Apex.LOG.warn(
                    "terrain: indexed drawing is not available ({}); 6 vertices per quad",
                    t.toString());
        }
        try {
            if (org.lwjgl.opengl.GLContext.getCapabilities().OpenGL43) {
                compact = IndirectCount.available() && (!indexed || Indexed.countAvailable());
                cmdStride = indexed ? 20 : 16;
                cullProg = Gpu.program("terrain cull", null, null, Shaders.cull(compact, indexed));
                if (compact) {
                    countBuf = GL15.glGenBuffers();
                    GL15.glBindBuffer(Gpu.SSBO, countBuf);
                    GL15.glBufferData(Gpu.SSBO, 3L * COUNT_STRIDE, Gpu.DYNAMIC);
                    statsBuf = GL15.glGenBuffers();
                    GL15.glBindBuffer(Gpu.SSBO, statsBuf);
                    GL15.glBufferData(Gpu.SSBO, Gpu.ints(16), Gpu.DYNAMIC);
                    GL15.glBindBuffer(Gpu.SSBO, 0);
                }
                reduceProg = Gpu.program("terrain hiz", null, null, Shaders.REDUCE);
                try {
                    sortProg = Gpu.program("terrain translucent sort", null, null, Shaders.TSORT);
                    GL20.glUseProgram(sortProg);
                    GL20.glUniform1i(GL20.glGetUniformLocation(sortProg, "uVerts"), 2);
                    GL20.glUniform1i(GL20.glGetUniformLocation(sortProg, "uPages"), 3);
                    sCamInt = GL20.glGetUniformLocation(sortProg, "uCamInt");
                    sCamFrac = GL20.glGetUniformLocation(sortProg, "uCamFrac");
                    GL20.glUseProgram(0);
                    sortSectBuf = GL15.glGenBuffers();
                    sortIdxBuf = GL15.glGenBuffers();
                } catch (Throwable t) {
                    sortProg = 0;
                    dev.apex.Apex.LOG.warn(
                            "terrain: GPU sorting of translucent quads unavailable ({})",
                            t.toString());
                }
                cVP = GL20.glGetUniformLocation(cullProg, "uVP");
                cCamInt = GL20.glGetUniformLocation(cullProg, "uCamInt");
                cCamFrac = GL20.glGetUniformLocation(cullProg, "uCamFrac");
                cScreen = GL20.glGetUniformLocation(cullProg, "uScreen");
                cLevels = GL20.glGetUniformLocation(cullProg, "uLevels");
                cMode = GL20.glGetUniformLocation(cullProg, "uMode");
                cFrame = GL20.glGetUniformLocation(cullProg, "uFrame");
                cCount = GL20.glGetUniformLocation(cullProg, "uCount");
                cHz = GL20.glGetUniformLocation(cullProg, "uHz");
                cFogCull = GL20.glGetUniformLocation(cullProg, "uFogCull2");
                cOccOn = GL20.glGetUniformLocation(cullProg, "uOccOn");
                cNear2 = GL20.glGetUniformLocation(cullProg, "uNear2");
                cOccFrame = GL20.glGetUniformLocation(cullProg, "uOccFrame");
                cBand = GL20.glGetUniformLocation(cullProg, "uBand");
                rFirst = GL20.glGetUniformLocation(reduceProg, "uFirst");
                rSrc = GL20.glGetUniformLocation(reduceProg, "uSrcSize");
                rDst = GL20.glGetUniformLocation(reduceProg, "uDstSize");
                rDepth = GL20.glGetUniformLocation(reduceProg, "uDepth");
                for (int i = 0; i < 3; i++) {
                    tupBuf[i] = GL15.glGenBuffers();
                    cmdBuf[i] = GL15.glGenBuffers();
                }
                originBuf = GL15.glGenBuffers();
                visA = GL15.glGenBuffers();
                try {
                    occProg =
                            Gpu.program(
                                    "terrain occlusion test",
                                    Shaders.OCC_VERTEX,
                                    Shaders.OCC_FRAGMENT,
                                    null);
                    oVP = GL20.glGetUniformLocation(occProg, "uVP");
                    oCamInt = GL20.glGetUniformLocation(occProg, "uCamInt");
                    oCamFrac = GL20.glGetUniformLocation(occProg, "uCamFrac");
                    oFrame = GL20.glGetUniformLocation(occProg, "uFrame");
                    oNear2 = GL20.glGetUniformLocation(occProg, "uNear2");
                    occBuf = GL15.glGenBuffers();
                    occVao = Gpu.emptyVao();
                } catch (Throwable t) {
                    occProg = 0;
                    dev.apex.Apex.LOG.warn(
                            "terrain: the occlusion test is unavailable ({})", t.toString());
                }
                visB = GL15.glGenBuffers();
                gpuReady = true;
            }
        } catch (Throwable t) {
            dev.apex.Apex.LOG.warn(
                    "terrain: no compute culling ({}); using the CPU path", t.toString());
            gpuDead = true;
        }
    }

    private boolean floodLazy, floodWant = true, floodValid;
    private int floodCx = Integer.MIN_VALUE, floodCy, floodCz, floodAt, floodSum, floodCulled;
    private byte[] floodIn = new byte[0];
    private int[] floodQ = new int[0], floodConn = new int[0];
    private byte[] jobIn = new byte[0];
    private int floodStarted, floodFinished, staleUntil = 1;
    private volatile int jobState;
    private int jobSide, jobSy, jobRange, jobCx, jobCy, jobCz, jobSum;
    private Thread floodThread;
    private volatile boolean floodStop;

    private boolean reached(Sect s) {
        return (!floodValid)
                || floodIn.length != grid.length
                || floodIn[gridIndex(s.cx, s.cy, s.cz)] != 0;
    }

    private void floodOpened(Sect s) {
        floodWant = true;
        if (floodValid
                && floodIn.length == grid.length
                && floodIn[gridIndex(s.cx, s.cy, s.cz)] != 0) {
            staleUntil = floodStarted + 1;
        }
    }

    private void flood() {
        if (camCx == Integer.MIN_VALUE) {
            return;
        }
        if (jobState == 2) {
            applyFlood();
        }
        final int ccx = (int) Math.floor(camX) >> 4, ccz = (int) Math.floor(camZ) >> 4;
        final int ccy = Math.max(0, Math.min(sy - 1, (int) Math.floor(camY) >> 4));
        if (ccx != floodCx || ccy != floodCy || ccz != floodCz) {
            floodWant = true;
        } else if (floodLazy && frame - floodAt >= 8) {
            floodWant = true;
        }
        if (floodWant && jobState == 0) {
            startFlood(ccx, ccy, ccz);
        }
        final boolean valid = floodFinished >= staleUntil && floodIn.length == grid.length;
        if (valid != floodValid) {
            floodValid = valid;
            tuplesDirty = tuplesNow = true;
            epoch++;
        }
    }

    private void startFlood(int ccx, int ccy, int ccz) {
        floodWant = floodLazy = false;
        floodAt = frame;
        floodCx = ccx;
        floodCy = ccy;
        floodCz = ccz;
        if (jobIn.length != grid.length) {
            jobIn = new byte[grid.length];
        }
        if (floodConn.length != grid.length) {
            floodConn = new int[grid.length];
            floodQ = new int[grid.length * 7 + 8];
        }
        final int range = radius + 1;
        final int[] conn = floodConn;
        Arrays.fill(conn, Visibility.ALL);
        for (int dx = -range; dx <= range; dx++) {
            for (int dz = -range; dz <= range; dz++) {
                for (int cy = 0; cy < sy; cy++) {
                    final int gi = gridIndex(ccx + dx, cy, ccz + dz);
                    final Sect s = grid[gi];
                    if (s != null && !s.dead && s.cx == ccx + dx && s.cz == ccz + dz) {
                        conn[gi] = s.conn;
                    }
                }
            }
        }
        jobSide = side;
        jobSy = sy;
        jobRange = range;
        jobCx = ccx;
        jobCy = ccy;
        jobCz = ccz;
        floodStarted++;
        if (floodThread == null) {
            floodStop = false;
            floodThread = new Thread(this::floodLoop, "Nyxel flood");
            floodThread.setDaemon(true);
            floodThread.setPriority(Thread.MIN_PRIORITY + 2);
            floodThread.start();
        }
        jobState = 1;
        java.util.concurrent.locks.LockSupport.unpark(floodThread);
    }

    private void floodLoop() {
        while (!floodStop) {
            if (jobState != 1) {
                java.util.concurrent.locks.LockSupport.park(this);
                continue;
            }
            final byte[] in = jobIn;
            Visibility.flood(jobSide, jobSy, jobRange, jobCx, jobCy, jobCz, floodConn, in, floodQ);
            int sum = 0;
            for (int i = 0; i < in.length; i++) {
                if (in[i] != 0) {
                    sum = sum * 31 + i;
                }
            }
            jobSum = sum;
            jobState = 2;
        }
    }

    private void applyFlood() {
        final byte[] done = jobIn;
        jobIn = floodIn;
        floodIn = done;
        floodFinished++;
        if (jobSum != floodSum) {
            floodSum = jobSum;
            tuplesDirty = tuplesNow = true;
            epoch++;
        }
        jobState = 0;
    }

    private void buildTuples() {
        tupFrame = tupBuilt = drawFrame;
        tuplesNow = false;
        final int[] cnt = tupNew;
        Arrays.fill(cnt, 0);
        floodCulled = 0;
        for (int i = 0, m = live.size(); i < m; i++) {
            final Sect s = live.get(i);
            if (!reached(s)) {
                floodCulled++;
                continue;
            }
            if (s.tallyCount != s.count || s.tallyMerge != mergeCutout) {
                Arrays.fill(s.tn, 0);
                for (int l = 0; l < 3; l++) {
                    final int into = mergeCutout && l == 2 ? 1 : l;
                    for (int f = 0; f < 7; f++) {
                        final int c = s.count[l * 7 + f];
                        if (c > 0) {
                            s.tn[into]++;
                        }
                    }
                }
                s.tallyCount = s.count;
                s.tallyMerge = mergeCutout;
            }
            cnt[0] += s.tn[0];
            cnt[1] += s.tn[1];
            cnt[2] += s.tn[2];
        }
        boolean all = true;
        for (int l = 0; l < 3; l++) {
            final int words = cnt[l] * 4;
            if (tupStage[l] == null || tupStage[l].capacity() < words) {
                tupStage[l] = Gpu.ints(Math.max(1024, words + words / 4));
            }
            tupStage[l].clear();
        }
        final IntBuffer o0 = tupStage[0], o1 = tupStage[1], o2 = tupStage[2];
        final boolean mc = mergeCutout;
        for (int i = 0, m = live.size(); i < m; i++) {
            final Sect s = live.get(i);
            if (s.tn[0] + s.tn[1] + s.tn[2] == 0 || !reached(s)) {
                continue;
            }
            final int base = s.page * Arena.PAGE_QUADS, slot = s.slot;
            final int[] sc = s.count, sf = s.first;
            for (int ll = 0; ll < 3; ll++) {
                final IntBuffer out = ll == 0 ? o0 : ll == 1 || mc ? o1 : o2;
                final int flag = ll == 2 && mc ? 256 : 0;
                final int at = ll * 7;
                for (int f = 0; f < 7; f++) {
                    final int c = sc[at + f];
                    if (c > 0) {
                        out.put((base + sf[at + f]) * 6).put(c * 6).put(slot).put(f | flag);
                        if (c > tupMaxQuads) {
                            tupMaxQuads = c;
                        }
                    }
                }
            }
        }
        for (int l = 0; l < 3; l++) {
            final int words = cnt[l] * 4;
            final IntBuffer out = tupStage[l];
            out.flip();
            if (!putBuffer(tupBuf, tupCap, l, out, words, Math.max(256, words + words / 4))) {
                all = false;
                continue;
            }
            tupCount[l] = cnt[l];
            if (cnt[l] > cmdCap[l]) {
                cmdCap[l] = cnt[l] + cnt[l] / 4 + 64;
                GL15.glBindBuffer(Gpu.INDIRECT, cmdBuf[l]);
                GL15.glBufferData(
                        Gpu.INDIRECT,
                        (long) cmdCap[l] * cmdStride * (compact ? BANDS : 1),
                        Gpu.DYNAMIC);
                GL15.glBindBuffer(Gpu.INDIRECT, 0);
            }
        }
        tuplesDirty = !all;
    }

    private boolean putBuffer(int[] ids, int[] caps, int i, IntBuffer src, int words, int growTo) {
        int target = ids[i];
        final boolean grow = words > caps[i];
        if (grow) {
            target = GL15.glGenBuffers();
            GL15.glBindBuffer(Gpu.SSBO, target);
            GL15.glBufferData(Gpu.SSBO, (long) growTo * 4, Gpu.DYNAMIC);
            GL15.glBindBuffer(Gpu.SSBO, 0);
        }
        int r = Staging.OK;
        if (words > 0) {
            final Staging st = arena.staging();
            r = st == null ? Staging.OFF : st.put(target, 0L, src, words);
            if (r == Staging.OFF) {
                GL15.glBindBuffer(Gpu.SSBO, target);
                src.limit(words);
                GL15.glBufferSubData(Gpu.SSBO, 0L, src);
                GL15.glBindBuffer(Gpu.SSBO, 0);
                r = Staging.OK;
            }
        }
        if (r == Staging.FULL) {
            if (grow) {
                dev.apex.gl.Del.buffer(target);
            }
            return false;
        }
        if (grow) {
            dev.apex.gl.Del.buffer(ids[i]);
            ids[i] = target;
            caps[i] = growTo;
        }
        return true;
    }

    private boolean uploadOrigins() {
        final int words = slotTop * 4 + 4;
        if (slotTop + 1 > slotCap) {
            slotCap = Math.max(32768, slotTop * 2 + 4096);
            for (int k = 0; k < 3; k++) {
                final int b = k == 0 ? visA : k == 1 ? visB : occBuf;
                if (b == 0) {
                    continue;
                }
                GL15.glBindBuffer(Gpu.SSBO, b);
                GL15.glBufferData(Gpu.SSBO, (long) slotCap * 4, Gpu.DYNAMIC);
                GL43.glClearBufferData(Gpu.SSBO, 33334, 36244, 5125, null);
            }
            occFrame = Integer.MIN_VALUE;
            GL15.glBindBuffer(Gpu.SSBO, 0);
            Arrays.fill(visMask, 0, Math.min(visMask.length, slotTop), 7);
            Arrays.fill(slotBorn, 0, Math.min(slotBorn.length, slotTop), drawFrame);
        }
        final int[] ids = {originBuf};
        final int[] caps = {originCap};
        if (originStage == null || originStage.capacity() < words) {
            originStage = Gpu.ints(Math.max(4096, words + words / 2));
        }
        originStage.clear();
        originStage.put(slotOrigin, 0, slotTop * 4).put(0).put(0).put(0).put(0).flip();
        if (!putBuffer(ids, caps, 0, originStage, words, words + words / 2 + 1024)) {
            return false;
        }
        originBuf = ids[0];
        originCap = caps[0];
        originsDirty = false;
        originSlots = slotTop;
        return true;
    }

    private int preCullFrame = Integer.MIN_VALUE,
            preCamFrame = Integer.MIN_VALUE,
            preIx,
            preIy,
            preIz;
    private float preFx, preFy, preFz;
    private final float[] preVp = new float[16];
    private final int[] preN = new int[3];

    public void preCull(double x, double y, double z, FloatBuffer mv, FloatBuffer proj) {
        if (arena == null || live.isEmpty() || program == 0 || !gpuReady || gpuDead) {
            return;
        }
        try {
            drawFrame = frame;
            multiply(proj, mv, vp);
            final int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
            final float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
            System.arraycopy(vp, 0, preVp, 0, 16);
            preIx = ix;
            preIy = iy;
            preIz = iz;
            preFx = fx;
            preFy = fy;
            preFz = fz;
            preCamFrame = drawFrame;
            final int fk = fogKey();
            fogCull2Now = fk != Integer.MIN_VALUE && fk == fogKeyRecorded ? fogCullRecorded : -1.0F;
            if ((pathCpu || !gpuLean) || !compact) {
                preSort(x, y, z, ix, iy, iz, fx, fy, fz);
                GL20.glUseProgram(0);
                return;
            }
            gpuPrep();
            host.viewport(wh);
            if (occFrame == drawFrame - 1) {
                dev.apex.gl.Brk.barrier(0x2000);
            }
            final int prevBuf = (drawFrame & 1) == 0 ? visB : visA,
                    curBuf = prevBuf == visA ? visB : visA;
            GL15.glBindBuffer(Gpu.SSBO, countBuf);
            COUNT_ZERO3.clear();
            GL15.glBufferSubData(Gpu.SSBO, 0L, COUNT_ZERO3);
            GL15.glBindBuffer(Gpu.SSBO, 0);
            int lastL = -1;
            for (int l = 0; l < 3; l++) {
                preN[l] = tupCount[l];
                if (tupCount[l] > 0) {
                    lastL = l;
                }
            }
            boolean firstL = true;
            for (int l = 0; l < 3; l++) {
                final int n = tupCount[l];
                if (n > 0) {
                    cullSame = !firstL;
                    cullHold = l != lastL;
                    cullAt(
                            l,
                            3,
                            prevBuf,
                            curBuf,
                            ix,
                            iy,
                            iz,
                            fx,
                            fy,
                            fz,
                            n,
                            false,
                            (long) l * COUNT_STRIDE);
                    firstL = false;
                }
            }
            cullSame = cullHold = false;
            preSort(x, y, z, ix, iy, iz, fx, fy, fz);
            GL20.glUseProgram(0);
            if (preN[0] > 0) {
                keepCount(4L, 16L);
                copyVisibility(curBuf);
            }
            preCullFrame = drawFrame;
        } catch (Throwable t) {
            gpuDead = true;
            GL20.glUseProgram(0);
            dev.apex.Apex.LOG.warn(
                    "terrain: GPU culling before the frame failed and is switched off ({})",
                    t.toString());
        }
    }

    private void preSort(
            double x, double y, double z, int ix, int iy, int iz, float fx, float fy, float fz) {
        sortFrame = Integer.MIN_VALUE;
        if (sortProg == 0) {
            return;
        }
        try {
            extractPlanes(vp);
            final long quadsCap = arena.bytes() / Arena.QUAD_BYTES;
            final long idxBytes = quadsCap * 24L;
            if (idxBytes > Integer.MAX_VALUE) {
                return;
            }
            if (sortIdxCap != idxBytes) {
                GL15.glBindBuffer(Gpu.SSBO, sortIdxBuf);
                GL15.glBufferData(Gpu.SSBO, idxBytes, Gpu.STATIC);
                GL15.glBindBuffer(Gpu.SSBO, 0);
                sortIdxCap = (int) idxBytes;
                sortEpoch++;
            }
            final int m = transList.size();
            if (keyBuf.length < m) {
                keyBuf = new long[Integer.highestOneBit(Math.max(1, m)) << 1];
            }
            final long[] key = keyBuf;
            final float fog2 = fogCull2Now;
            final double kx = x - keyX, ky = y - keyY, kz = z - keyZ;
            final boolean keep =
                    keyAge < 6
                            && keyVer == transVer
                            && keyM == m
                            && keyEpoch == sortEpoch
                            && keyFog == fog2
                            && kx * kx + ky * ky + kz * kz < 0.0625
                            && Arrays.equals(vp, 0, 12, keyVp, 0, 12);
            int n;
            if (keep) {
                n = keyN;
                keyAge++;
            } else {
                n = 0;
                for (int i = 0; i < m; i++) {
                    final Sect s = transList.get(i);
                    if (s.transCount == 0
                            || !reached(s)
                            || (long) s.page * Arena.PAGE_QUADS + s.first[TRANS] + s.transCount
                                    > quadsCap) continue;
                    final float ox = (float) (s.cx * 16 - x),
                            oy = (float) (s.cy * 16 - y),
                            oz = (float) (s.cz * 16 - z);
                    if (!box(ox, oy, oz) || fogged(ox, oy, oz, fog2)) continue;
                    final float dx = ox + 8, dy = oy + 8, dz = oz + 8;
                    key[n++] = (long) Float.floatToIntBits(dx * dx + dy * dy + dz * dz) << 32 | i;
                }
                Arrays.sort(key, 0, n);
                keyN = n;
                keyVer = transVer;
                keyM = m;
                keyEpoch = sortEpoch;
                keyFog = fog2;
                keyX = x;
                keyY = y;
                keyZ = z;
                keyAge = 0;
                System.arraycopy(vp, 0, keyVp, 0, 12);
            }
            sortN = 0;
            if (n == 0) {
                sortFrame = drawFrame;
                return;
            }
            if (sortCounts.capacity() < n) {
                sortCounts = Gpu.ints(Integer.highestOneBit(n) << 1);
                sortOffsets =
                        java.nio.ByteBuffer.allocateDirect((Integer.highestOneBit(n) << 1) * 8)
                                .order(java.nio.ByteOrder.nativeOrder())
                                .asLongBuffer();
            }
            if (sortStage.capacity() < n * 4) {
                sortStage = Gpu.ints(Integer.highestOneBit(n * 4) << 1);
            }
            sortCounts.clear();
            sortOffsets.clear();
            sortStage.clear();
            int jobs = 0;
            long budget = SORT_QUADS_PER_FRAME;
            for (int k = n - 1; k >= 0; k--) {
                final Sect s = transList.get((int) key[k]);
                final int first = s.page * Arena.PAGE_QUADS + s.first[TRANS], cnt = s.transCount;
                final boolean fresh =
                        s.sortEpoch != sortEpoch || s.sortFirst != first || s.sortCount != cnt;
                boolean resort = false;
                if (!fresh) {
                    final double cdx = x - s.sortX, cdy = y - s.sortY, cdz = z - s.sortZ;
                    final double far = Math.sqrt(Float.intBitsToFloat((int) (key[k] >>> 32)));
                    final double thr = (s.transSheet ? 0.5 : 0.1) + far * 0.02;
                    resort = cdx * cdx + cdy * cdy + cdz * cdz > thr * thr && budget > 0;
                }
                if (fresh || resort) {
                    sortStage.put(first).put(cnt).put(0).put(0);
                    jobs++;
                    budget -= cnt;
                    s.sortEpoch = sortEpoch;
                    s.sortFirst = first;
                    s.sortCount = cnt;
                    s.sortX = x;
                    s.sortY = y;
                    s.sortZ = z;
                }
                sortCounts.put(cnt * 6);
                sortOffsets.put((long) first * 24L);
            }
            sortCounts.flip();
            sortOffsets.flip();
            sortStage.flip();
            if (jobs > 0) {
                for (int done = 0; done < jobs; done += 65535) {
                    final int part = Math.min(65535, jobs - done);
                    sortStage.position(done * 4).limit((done + part) * 4);
                    GL15.glBindBuffer(Gpu.SSBO, sortSectBuf);
                    if (sortSectCap < part * 16) {
                        sortSectCap = Integer.highestOneBit(part * 16) << 1;
                        GL15.glBufferData(Gpu.SSBO, sortSectCap, Gpu.DYNAMIC);
                    }
                    GL15.glBufferSubData(Gpu.SSBO, 0L, sortStage);
                    GL15.glBindBuffer(Gpu.SSBO, 0);
                    GL20.glUseProgram(sortProg);
                    GL20.glUniform3i(sCamInt, ix, iy, iz);
                    GL20.glUniform3f(sCamFrac, fx, fy, fz);
                    arena.bind();
                    GL30.glBindBufferBase(Gpu.SSBO, 0, sortSectBuf);
                    GL30.glBindBufferBase(Gpu.SSBO, 1, sortIdxBuf);
                    dev.apex.gl.Brk.dispatch(part, 1, 1);
                    GL30.glBindBufferBase(Gpu.SSBO, 0, 0);
                    GL30.glBindBufferBase(Gpu.SSBO, 1, 0);
                }
                dev.apex.gl.Brk.barrier(0x2 | 0x2000);
                GL15.glBindBuffer(Gpu.SSBO, 0);
            }
            sortN = n;
            sortFrame = drawFrame;
        } catch (Throwable t) {
            sortProg = 0;
            sortFrame = Integer.MIN_VALUE;
            GL30.glBindBufferBase(Gpu.SSBO, 0, 0);
            GL30.glBindBufferBase(Gpu.SSBO, 1, 0);
            dev.apex.Apex.LOG.warn(
                    "terrain: GPU sorting of translucent quads failed and is off ({}); translucent layers as before",
                    t.toString());
        }
    }

    private static final long SORT_QUADS_PER_FRAME = 262_144L;
    private int keyN, keyM, keyEpoch, keyAge = 99, transVer;
    private int keyVer;
    private float keyFog;
    private double keyX, keyY, keyZ;
    private final float[] keyVp = new float[12];
    private int sortEpoch = 1, sortN;
    private IntBuffer sortCounts = Gpu.ints(1024);
    private java.nio.LongBuffer sortOffsets =
            java.nio.ByteBuffer.allocateDirect(8 * 1024)
                    .order(java.nio.ByteOrder.nativeOrder())
                    .asLongBuffer();

    private boolean drawSorted(int ix, int iy, int iz, float fx, float fy, float fz) {
        if (sortFrame != drawFrame || !preCamSame(ix, iy, iz, fx, fy, fz)) {
            return false;
        }
        if (sortN == 0) {
            return true;
        }
        GL20.glUniform1i(uIndexed, 1);
        GL15.glBindBuffer(Indexed.ELEMENT_ARRAY, sortIdxBuf);
        try {
            Indexed.multiDrawAt(GL11.GL_TRIANGLES, sortCounts, sortOffsets, sortN);
        } catch (Throwable t) {
            sortProg = 0;
            dev.apex.Apex.LOG.warn(
                    "terrain: drawing the GPU-sorted translucent quads failed ({}); translucent layers as before",
                    t.toString());
        }
        if (indexed) {
            Indexed.bind();
        } else {
            GL15.glBindBuffer(Indexed.ELEMENT_ARRAY, 0);
        }
        return sortProg != 0;
    }

    private void occlusionTest(int ix, int iy, int iz, float fx, float fy, float fz) {
        final int boxes = Math.min(slotTop, originSlots);
        if ((occProg == 0 || occBuf == 0 || boxes <= 0 || slotCap < boxes || originsDirty)
                || Minecraft.getInstance().options.anaglyph) {
            return;
        }
        if (!occGateOn && ++occIdle >= 600) {
            occGateOn = true;
            occN = -24;
            occSum = 0L;
        }
        if (!occGateOn) {
            return;
        }
        final long now = System.nanoTime();
        if (occFrame != Integer.MIN_VALUE && now - occAt < SLOW_NS) {
            return;
        }
        occAt = now;
        try {
            final boolean wasCull = dev.apex.misc.LegionState.cull,
                    wasMask = dev.apex.misc.LegionState.depthMask;
            final int wasFunc = dev.apex.misc.LegionState.depthFunc;
            com.mojang.blaze3d.platform.GlStateManager.colorMask(false, false, false, false);
            com.mojang.blaze3d.platform.GlStateManager.depthMask(false);
            com.mojang.blaze3d.platform.GlStateManager.depthFunc(515);
            com.mojang.blaze3d.platform.GlStateManager.disableCull();
            GL20.glUseProgram(occProg);
            f16.clear();
            f16.put(vp).flip();
            GL20.glUniformMatrix4(oVP, false, f16);
            GL20.glUniform3i(oCamInt, ix, iy, iz);
            GL20.glUniform3f(oCamFrac, fx, fy, fz);
            GL30.glUniform1ui(oFrame, drawFrame);
            GL20.glUniform1f(oNear2, OCC_NEAR2);
            GL30.glBindBufferBase(Gpu.SSBO, 2, originBuf);
            GL30.glBindBufferBase(Gpu.SSBO, 6, occBuf);
            GL30.glBindVertexArray(occVao);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 36, boxes);
            GL30.glBindVertexArray(vao);
            GL30.glBindBufferBase(Gpu.SSBO, 2, 0);
            GL30.glBindBufferBase(Gpu.SSBO, 6, 0);
            GL15.glBindBuffer(Gpu.SSBO, 0);
            GL20.glUseProgram(program);
            com.mojang.blaze3d.platform.GlStateManager.colorMask(true, true, true, true);
            com.mojang.blaze3d.platform.GlStateManager.depthMask(wasMask);
            com.mojang.blaze3d.platform.GlStateManager.depthFunc(wasFunc);
            if (wasCull) {
                com.mojang.blaze3d.platform.GlStateManager.enableCull();
            }
            occFrame = drawFrame;
        } catch (Throwable t) {
            occProg = 0;
            dev.apex.Apex.LOG.warn(
                    "terrain: the occlusion test failed and is off ({})", t.toString());
        }
    }

    private static float fogCullFromState() {
        if (!Fog.fogEnabled()) {
            return -1.0F;
        }
        final int mode = Fog.fogMode();
        final float d;
        if (mode == 9729) {
            d = Fog.terrainEnd();
        } else if (mode == 2048) {
            d = 5.55F / Math.max(1.0e-4F, Fog.fogDensity());
        } else if (mode == 2049) {
            d = 2.36F / Math.max(1.0e-4F, Fog.fogDensity());
        } else {
            return -1.0F;
        }
        if (!(d > 0.0F) || d > 100_000.0F) {
            return -1.0F;
        }
        final float e = d + 2.0F;
        return e * e;
    }

    private static int fogKey() {
        try {
            final Minecraft mc = Minecraft.getInstance();
            final net.minecraft.entity.Entity e = mc.getCamera();
            if (e == null || mc.world == null) {
                return Integer.MIN_VALUE;
            }
            final net.minecraft.block.Block b =
                    net.minecraft.client.render.Camera.getBlockInside(mc.world, e, 1.0F);
            int k = System.identityHashCode(b.getMaterial());
            if (e instanceof net.minecraft.entity.living.LivingEntity
                    && ((net.minecraft.entity.living.LivingEntity) e)
                            .hasStatusEffect(
                                    net.minecraft.entity.living.effect.StatusEffect.BLINDNESS)) {
                k ^= 0x5A5A5A5A;
            }
            return k;
        } catch (Throwable t) {
            return Integer.MIN_VALUE;
        }
    }

    private static boolean fogged(float ox, float oy, float oz, float fog2) {
        if (fog2 < 0.0F) {
            return false;
        }
        final float dx = Math.max(Math.max(ox - 0.25F, -(ox + 16.25F)), 0.0F);
        final float dy = Math.max(Math.max(oy - 0.25F, -(oy + 16.25F)), 0.0F);
        final float dz = Math.max(Math.max(oz - 0.25F, -(oz + 16.25F)), 0.0F);
        return dx * dx + dy * dy + dz * dz > fog2;
    }

    private boolean preCamSame(int ix, int iy, int iz, float fx, float fy, float fz) {
        if (preCamFrame != drawFrame) {
            return false;
        }
        if (Math.abs((ix - preIx) + (fx - preFx)) > 1.0e-3F
                || Math.abs((iy - preIy) + (fy - preFy)) > 1.0e-3F
                || Math.abs((iz - preIz) + (fz - preFz)) > 1.0e-3F) {
            return false;
        }
        for (int i = 0; i < 16; i++) {
            if (Math.abs(vp[i] - preVp[i]) > 1.0e-4F * Math.max(1.0F, Math.abs(preVp[i]))) {
                return false;
            }
        }
        return true;
    }

    private void gpuPrep() {
        if (originsDirty && uploadedFrame != drawFrame) {
            uploadedFrame = drawFrame;
            uploadOrigins();
        }
        if (tuplesDirty && tupFrame != drawFrame && (tuplesNow || drawFrame - tupBuilt >= 3)) {
            if (originsDirty) {
                tupFrame = drawFrame;
            } else {
                buildTuples();
            }
        }
        arena.flushCopies();
        if (arena.staging() != null) {
            arena.staging().flush();
        }
    }

    private void drawGpu(int layer, int ix, int iy, int iz, float fx, float fy, float fz) {
        final int l = layer == Mesh.SOLID ? 0 : layer == Mesh.CUTOUT_MIPPED ? 1 : 2;
        if (gpuLean && compact) {
            if (preCullFrame == drawFrame && preCamSame(ix, iy, iz, fx, fy, fz)) {
                if (l == 0) {
                    gpuDrawn = true;
                }
                final int pn = preN[l];
                if (pn > 0) {
                    drawIndirectAt(l, pn, (long) l * COUNT_STRIDE);
                }
                return;
            }
        }
        gpuPrep();
        final int n = tupCount[l];
        if (n == 0) {
            return;
        }
        host.viewport(wh);
        final int prevBuf = (drawFrame & 1) == 0 ? visB : visA,
                curBuf = prevBuf == visA ? visB : visA;
        if (gpuLean) {
            cull(l, 3, prevBuf, curBuf, ix, iy, iz, fx, fy, fz, n);
            if (l == 0) {
                keepCount(4L, 16L);
                copyVisibility(curBuf);
                gpuDrawn = true;
            }
            drawIndirect(l, n);
            return;
        }
        if (l == 0) {
            cull(l, 0, prevBuf, curBuf, ix, iy, iz, fx, fy, fz, n);
            keepCount(0L, 4L);
            drawIndirect(l, n);
            buildPyramid();
            hzFrame = true;
            cull(l, 1, prevBuf, curBuf, ix, iy, iz, fx, fy, fz, n);
            keepCount(4L, 16L);
            copyVisibility(curBuf);
            drawIndirect(l, n);
            gpuDrawn = true;
        } else {
            if (!hzFrame) {
                buildPyramid();
                hzFrame = true;
            }
            cull(l, 2, prevBuf, curBuf, ix, iy, iz, fx, fy, fz, n);
            drawIndirect(l, n);
        }
    }

    private static final int ALREADY = 0x911A, SATISFIED = 0x911C;

    private boolean ensureVisRing() {
        if (visRing != 0 && visStride >= slotCap + 8) {
            return true;
        }
        if (!visOk) {
            return false;
        }
        try {
            if (!org.lwjgl.opengl.GLContext.getCapabilities().OpenGL44) {
                visOk = false;
                return false;
            }
            if (poolRing != 0 && poolAlloc >= slotCap + 8 && visRing == 0) {
                dropVisRing(false);
                visRing = poolRing;
                visInts = poolInts;
                visAlloc = poolAlloc;
                poolRing = 0;
                poolInts = null;
                visStride = slotCap + 8;
                return true;
            }
            dropVisRing(false);
            visStride = slotCap + 8;
            final long bytes = (long) visStride * 4L * VIS_ENTRIES;
            final int b = GL15.glGenBuffers();
            GL15.glBindBuffer(36662, b);
            GL44.glBufferStorage(36662, bytes, 0x1 | 0x40 | 0x80);
            final java.nio.ByteBuffer m =
                    GL30.glMapBufferRange(36662, 0L, bytes, 0x1 | 0x40 | 0x80, null);
            GL15.glBindBuffer(36662, 0);
            if (m == null) {
                dev.apex.gl.Del.buffer(b);
                visOk = false;
                return false;
            }
            visRing = b;
            visAlloc = visStride;
            visInts = m.order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
            return true;
        } catch (Throwable t) {
            visOk = false;
            dev.apex.Apex.LOG.warn(
                    "terrain: visibility read-back unavailable ({}); entities and block entities use the frustum only",
                    t.toString());
            return false;
        }
    }

    private void dropVisRing(boolean keep) {
        for (int i = 0; i < VIS_ENTRIES; i++) {
            if (visPending[i] && visSync[i] != 0L) {
                Sync.delete(visSync[i]);
            }
            visPending[i] = false;
            visSync[i] = 0L;
        }
        visHead = visTail = 0;
        if (keep && visRing != 0 && visInts != null) {
            if (poolRing != 0) {
                Staging.later(poolRing);
            }
            poolRing = visRing;
            poolInts = visInts;
            poolAlloc = visAlloc;
            visRing = 0;
            visInts = null;
            return;
        }
        if (visRing != 0) {
            Staging.later(visRing);
            visRing = 0;
            visInts = null;
        }
    }

    private void keepCount(long at, long bytes) {
        if (!compact) {
            return;
        }
        GL15.glBindBuffer(36662, countBuf);
        GL15.glBindBuffer(36663, statsBuf);
        dev.apex.gl.Brk.copyBuffer(36662, 36663, 0L, at, bytes);
        GL15.glBindBuffer(36662, 0);
        GL15.glBindBuffer(36663, 0);
    }

    private void copyVisibility(int curBuf) {
        if (slotTop == 0 || !ensureVisRing() || visHead - visTail >= VIS_ENTRIES) {
            return;
        }
        final long now = System.nanoTime();
        if (visReads >= 3 && now - visAt < SLOW_NS) {
            return;
        }
        visAt = now;
        final int e = visHead % VIS_ENTRIES;
        GL15.glBindBuffer(36662, curBuf);
        GL15.glBindBuffer(36663, visRing);
        dev.apex.gl.Brk.copyBuffer(
                36662, 36663, 0L, (long) e * visStride * 4L, (long) slotTop * 4L);
        if (compact) {
            GL15.glBindBuffer(36662, statsBuf);
            dev.apex.gl.Brk.copyBuffer(
                    36662, 36663, 0L, ((long) e * visStride + slotCap) * 4L, 20L);
        }
        GL15.glBindBuffer(36662, 0);
        GL15.glBindBuffer(36663, 0);
        visFrame[e] = drawFrame;
        visSlots[e] = slotTop;
        if (FrameFence.on()) {
            visMark[e] = FrameFence.mark();
        } else {
            visMark[e] = 0L;
            visSync[e] = Sync.fence();
        }
        visPending[e] = true;
        visHead++;
    }

    private void pollVisibility() {
        while (visTail < visHead) {
            final int e = visTail % VIS_ENTRIES;
            final boolean passed;
            if (visMark[e] != 0L) {
                passed = FrameFence.passed(visMark[e]);
            } else {
                final int st = visSync[e] == 0L ? ALREADY : Sync.await(visSync[e], false, 0L);
                passed = st == ALREADY || st == SATISFIED;
                if (passed && visSync[e] != 0L) {
                    Sync.delete(visSync[e]);
                    visSync[e] = 0L;
                }
            }
            if (!passed) {
                return;
            }
            visTail++;
            visPending[e] = false;
            if (compact) {
                final int c = e * visStride + slotCap;
                if (occGateOn && ++occN > 0) {
                    occSum += visInts.get(c + 4);
                    if (occN >= 240) {
                        if (occSum / occN < Math.max(4, tupCount[0] / 100)) {
                            occGateOn = false;
                            occIdle = 0;
                        }
                        occSum = occN = 0;
                    }
                }
            }
            final int n = Math.min(visSlots[e], Math.min(slotTop, visMask.length));
            final int base = e * visStride, stamp = visFrame[e];
            for (int s = 0; s < n; s++) {
                if (stamp >= slotBorn[s]) {
                    visMask[s] = (visMask[s] << 1 | (visInts.get(base + s) == stamp ? 1 : 0)) & 7;
                }
            }
            visReads++;
        }
    }

    public boolean visible(
            double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if ((!gpuDrawn) || visReads < 3) {
            return true;
        }
        final double ex = camX, ey = camY, ez = camZ;
        if (minX - 2 <= ex
                && ex <= maxX + 2
                && minY - 2 <= ey
                && ey <= maxY + 2
                && minZ - 2 <= ez
                && ez <= maxZ + 2) {
            return true;
        }
        final int x0 = (int) Math.floor(minX) >> 4, x1 = (int) Math.floor(maxX) >> 4;
        final int y0 = (int) Math.floor(minY) >> 4, y1 = (int) Math.floor(maxY) >> 4;
        final int z0 = (int) Math.floor(minZ) >> 4, z1 = (int) Math.floor(maxZ) >> 4;
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 64L) {
            return true;
        }
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    if (sectionSeen(x, y, z)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean sectionSeen(int cx, int cy, int cz) {
        final Sect s = peek(cx, cy, cz);
        return s == null || seen(s);
    }

    private boolean seen(Sect s) {
        if (s.slot < 0 || !s.solid || visMask[s.slot] != 0) {
            return true;
        }
        final Sect t = s.twin;
        return t != null && t.slot >= 0 && visMask[t.slot] != 0;
    }

    private void cull(
            int l,
            int mode,
            int prevBuf,
            int curBuf,
            int ix,
            int iy,
            int iz,
            float fx,
            float fy,
            float fz,
            int n) {
        cullAt(l, mode, prevBuf, curBuf, ix, iy, iz, fx, fy, fz, n, true, 0L);
    }

    private void cullAt(
            int l,
            int mode,
            int prevBuf,
            int curBuf,
            int ix,
            int iy,
            int iz,
            float fx,
            float fy,
            float fz,
            int n,
            boolean zero,
            long countAt) {
        if (!cullSame) {
            GL20.glUseProgram(cullProg);
            f16.clear();
            f16.put(vp).flip();
            GL20.glUniformMatrix4(cVP, false, f16);
            GL20.glUniform3i(cCamInt, ix, iy, iz);
            GL20.glUniform3f(cCamFrac, fx, fy, fz);
            GL20.glUniform2f(cScreen, wh[0], wh[1]);
            GL20.glUniform1i(cLevels, levels);
            GL20.glUniform1i(cMode, mode);
            GL30.glUniform1ui(cFrame, drawFrame);
        }
        GL30.glUniform1ui(cCount, n);
        if (!cullSame) {
            GL20.glUniform1i(cHz, 13);
            GL20.glUniform1f(cFogCull, fogCull2Now);
            final boolean occOk = occProg != 0 && occBuf != 0 && occFrame != Integer.MIN_VALUE;
            GL20.glUniform1i(
                    cOccOn,
                    !occOk
                            ? 0
                            : occFrame == drawFrame - 1
                                    ? 2
                                    : System.nanoTime() - occAt < 50_000_000L ? 1 : 0);
            GL30.glUniform1ui(cOccFrame, occFrame);
            GL20.glUniform1f(cBand, BANDS / (radius * 16.0F + 16.0F));
            GL20.glUniform1f(cNear2, OCC_NEAR2);
            if (occBuf != 0) {
                GL30.glBindBufferBase(Gpu.SSBO, 6, occBuf);
            }
            GL30.glBindBufferBase(Gpu.SSBO, 2, originBuf);
            GL30.glBindBufferBase(Gpu.SSBO, 3, prevBuf);
            GL30.glBindBufferBase(Gpu.SSBO, 4, curBuf);
        }
        GL30.glBindBufferBase(Gpu.SSBO, 0, cmdBuf[l]);
        GL30.glBindBufferBase(Gpu.SSBO, 1, tupBuf[l]);
        if (compact) {
            if (zero) {
                GL15.glBindBuffer(Gpu.SSBO, countBuf);
                COUNT_ZERO.clear();
                GL15.glBufferSubData(Gpu.SSBO, countAt, COUNT_ZERO);
            }
            GL30.glBindBufferRange(Gpu.SSBO, 5, countBuf, countAt, 64L);
        }
        dev.apex.gl.Brk.dispatch((n + 63) / 64, 1, 1);
        dev.apex.gl.Brk.barrier(0x40 | 0x2000 | 0x100 | 0x200);
        if (!cullHold) {
            for (int i = 0; i < 7; i++) {
                GL30.glBindBufferBase(Gpu.SSBO, i, 0);
            }
            GL15.glBindBuffer(Gpu.SSBO, 0);
            GL20.glUseProgram(program);
        }
    }

    private boolean cullSame, cullHold;

    private void drawIndirect(int l, int n) {
        drawIndirectAt(l, n, 0L);
    }

    private void drawIndirectAt(int l, int n, long countAt) {
        TerrainStats.count(n, (long) n * tupMaxQuads * 6L);
        if (indexed) {
            Indexed.ensure(tupMaxQuads);
        }
        GL20.glUniform1i(uIndexed, indexed ? 1 : 0);
        GL15.glBindBuffer(Gpu.INDIRECT, cmdBuf[l]);
        if (compact) {
            GL15.glBindBuffer(IndirectCount.PARAMETER, countBuf);
            try {
                for (int b = 0; b < BANDS; b++) {
                    final long at = (long) b * n * cmdStride, cnt = countAt + 16L + 4L * b;
                    if (indexed) {
                        Indexed.drawCountAt(GL11.GL_TRIANGLES, at, cnt, n, 20);
                    } else {
                        IndirectCount.drawAt(GL11.GL_TRIANGLES, at, cnt, n, 16);
                    }
                }
            } catch (Throwable t) {
                throw new IllegalStateException("glMultiDraw*IndirectCount failed", t);
            }
            GL15.glBindBuffer(IndirectCount.PARAMETER, 0);
        } else if (indexed) {
            GL43.glMultiDrawElementsIndirect(GL11.GL_TRIANGLES, Indexed.UNSIGNED_INT, 0L, n, 20);
        } else {
            GL43.glMultiDrawArraysIndirect(GL11.GL_TRIANGLES, 0L, n, 16);
        }
        GL15.glBindBuffer(Gpu.INDIRECT, 0);
    }

    private void buildPyramid() {
        final int w = Math.max(1, wh[0]), h = Math.max(1, wh[1]);
        if (depthTex == 0 || w != texW || h != texH) {
            if (depthTex != 0) {
                dev.apex.gl.Del.texture(depthTex);
                dev.apex.gl.Del.texture(hzTex);
            }
            texW = w;
            texH = h;
            hzW = Math.max(1, w / 2);
            hzH = Math.max(1, h / 2);
            levels = Math.max(1, (31 - Integer.numberOfLeadingZeros(Math.max(hzW, hzH))) - 2);
            depthTex = GL11.glGenTextures();
            GL13.glActiveTexture(33984 + 14);
            GL11.glBindTexture(3553, depthTex);
            GL11.glTexImage2D(3553, 0, 36012, w, h, 0, 6402, 5126, (java.nio.ByteBuffer) null);
            GL11.glTexParameteri(3553, 10241, 9728);
            GL11.glTexParameteri(3553, 10240, 9728);
            hzTex = GL11.glGenTextures();
            GL13.glActiveTexture(33984 + 13);
            GL11.glBindTexture(3553, hzTex);
            GL42.glTexStorage2D(3553, levels, 33326, hzW, hzH);
            GL11.glTexParameteri(3553, 10241, 9984);
            GL11.glTexParameteri(3553, 10240, 9728);
        }
        GL13.glActiveTexture(33984 + 14);
        GL11.glBindTexture(3553, depthTex);
        GL11.glCopyTexSubImage2D(3553, 0, 0, 0, 0, 0, w, h);
        GL20.glUseProgram(reduceProg);
        GL20.glUniform1i(rDepth, 14);
        int sw = w, sh = h;
        for (int level = 0; level < levels; level++) {
            final int dw = Math.max(1, hzW >> level), dh = Math.max(1, hzH >> level);
            GL42.glBindImageTexture(0, hzTex, level, false, 0, 35001, 33326);
            if (level > 0) {
                GL42.glBindImageTexture(1, hzTex, level - 1, false, 0, 35000, 33326);
            }
            GL20.glUniform1i(rFirst, level == 0 ? 1 : 0);
            GL20.glUniform2i(rSrc, sw, sh);
            GL20.glUniform2i(rDst, dw, dh);
            dev.apex.gl.Brk.dispatch((dw + 7) / 8, (dh + 7) / 8, 1);
            dev.apex.gl.Brk.barrier(0x20 | 0x8);
            sw = dw;
            sh = dh;
        }
        GL13.glActiveTexture(33984 + 13);
        GL11.glBindTexture(3553, hzTex);
        GL13.glActiveTexture(33984);
        GL20.glUseProgram(program);
    }

    private boolean box(float ox, float oy, float oz) {
        final float mx = ox - 1, my = oy - 1, mz = oz - 1;
        for (int p = 0; p < 6; p++) {
            final float a = planes[p * 4],
                    b = planes[p * 4 + 1],
                    c = planes[p * 4 + 2],
                    d = planes[p * 4 + 3];
            final float px = a >= 0 ? mx + 18 : mx,
                    py = b >= 0 ? my + 18 : my,
                    pz = c >= 0 ? mz + 18 : mz;
            if (a * px + b * py + c * pz + d < 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean facingVisible(int f, float ox, float oy, float oz) {
        final float o = f % 3 == 0 ? ox : f % 3 == 1 ? oy : oz;
        if (f < 3) return o <= 2.5F;
        if (f < 6) return o > -19.5F;
        return true;
    }

    private void ensure(int n) {
        if (firsts.capacity() < n) {
            final int c = Integer.highestOneBit(n) << 1;
            firsts = Gpu.ints(c);
            counts = Gpu.ints(c);
        }
    }

    private Sect[] cullList = new Sect[0];
    private float[] cullOff = new float[0];
    private int cullN;
    private final float[] cullVp = new float[16];
    private double cullX, cullY, cullZ;
    private int cullEpoch = -1, cullLive = -1, cullLiveVer = -1, liveVer;
    private float cullFog;
    private int cullAudit, cullPageVer = -1, pageVer, cullGen;

    private void cullVisible(double x, double y, double z) {
        final boolean same =
                cullEpoch == epoch
                        && cullLive == live.size()
                        && cullLiveVer == liveVer
                        && cullPageVer == pageVer
                        && cullFog == fogCull2Now
                        && cullX == x
                        && cullY == y
                        && cullZ == z
                        && Arrays.equals(cullVp, vp);
        final boolean audit = same && (++cullAudit & 255) == 0;
        if (same && !audit) {
            return;
        }
        final int m = live.size();
        if (cullList.length < m) {
            cullList = new Sect[m * 2];
            cullOff = new float[m * 6];
        }
        final float fog2 = fogCull2Now;
        final boolean flood = floodValid && floodIn.length == grid.length;
        final byte[] fin = floodIn;
        final float[] pl = planes;
        int n = 0;
        for (int i = 0; i < m; i++) {
            final Sect s = live.get(i);
            final float ox = (float) (s.cx * 16 - x),
                    oy = (float) (s.cy * 16 - y),
                    oz = (float) (s.cz * 16 - z);
            final float mx = ox - 1, my = oy - 1, mz = oz - 1;
            boolean in = true;
            for (int q = 0; q < 24; q += 4) {
                final float a = pl[q], b = pl[q + 1], c = pl[q + 2];
                if (a * (a >= 0 ? mx + 18 : mx)
                                + b * (b >= 0 ? my + 18 : my)
                                + c * (c >= 0 ? mz + 18 : mz)
                                + pl[q + 3]
                        < 0) {
                    in = false;
                    break;
                }
            }
            if (!in
                    || flood && fin[colSlot(s.cx, s.cz) * sy + s.cy] == 0
                    || fogged(ox, oy, oz, fog2)) {
                continue;
            }
            cullList[n] = s;
            cullOff[n * 3] = ox;
            cullOff[n * 3 + 1] = oy;
            cullOff[n * 3 + 2] = oz;
            n++;
        }
        cullN = n;
        cullEpoch = epoch;
        cullLive = m;
        cullLiveVer = liveVer;
        cullPageVer = pageVer;
        cullGen++;
        cullFog = fog2;
        cullX = x;
        cullY = y;
        cullZ = z;
        System.arraycopy(vp, 0, cullVp, 0, 16);
    }

    private final IntBuffer[] cmdF = new IntBuffer[3],
            cmdC = new IntBuffer[3],
            cmdB = new IntBuffer[3];
    private final int[] cmdN = new int[3], cmdQ = new int[3], cmdGen = {-1, -1, -1};

    private void drawCpu(int layer, double x, double y, double z) {
        cullVisible(x, y, z);
        final int l = layer < 3 ? layer : 0;
        if (layer < 3 && cmdGen[l] == cullGen && cmdF[l] != null) {
            cmdF[l].clear().limit(cmdN[l]);
            cmdC[l].clear().limit(cmdN[l]);
            cmdB[l].clear().limit(cmdN[l]);
            if (cmdN[l] > 0) {
                issueCpu(cmdF[l], cmdC[l], cmdB[l], cmdN[l], cmdQ[l]);
            }
            return;
        }
        ensure(live.size() * 7 + 8);
        if (bases.capacity() < firsts.capacity()) {
            bases = Gpu.ints(firsts.capacity());
        }
        firsts.clear();
        counts.clear();
        bases.clear();
        int n = 0, maxQ = 0;
        for (int i = 0, m = cullN; i < m; i++) {
            final Sect s = cullList[i];
            final float ox = cullOff[i * 3], oy = cullOff[i * 3 + 1], oz = cullOff[i * 3 + 2];
            final int base = s.page * Arena.PAGE_QUADS;
            int end = -1, run = 0;
            for (int f = 0; f < 7; f++) {
                final int c = s.count[layer * 7 + f];
                if (c > 0 && facingVisible(f, ox, oy, oz)) {
                    final int q = base + s.first[layer * 7 + f];
                    if (q == end) {
                        run += c;
                        final int k = n - 1;
                        counts.put(k, run * 6);
                        maxQ = Math.max(maxQ, run);
                    } else {
                        firsts.put(q * 6);
                        bases.put(q * 4);
                        counts.put(c * 6);
                        run = c;
                        maxQ = Math.max(maxQ, c);
                        n++;
                    }
                    end = q + c;
                }
            }
        }
        if (layer < 3) {
            try {
                if (cmdF[l] == null || cmdF[l].capacity() < firsts.capacity()) {
                    cmdF[l] = Gpu.ints(firsts.capacity());
                    cmdC[l] = Gpu.ints(firsts.capacity());
                    cmdB[l] = Gpu.ints(firsts.capacity());
                }
                cmdF[l].clear();
                cmdC[l].clear();
                cmdB[l].clear();
                for (int k = 0; k < n; k++) {
                    cmdF[l].put(k, firsts.get(k));
                    cmdC[l].put(k, counts.get(k));
                    cmdB[l].put(k, bases.get(k));
                }
                cmdN[l] = n;
                cmdQ[l] = maxQ;
                cmdGen[l] = cullGen;
            } catch (RuntimeException e) {
                cmdGen[l] = -1;
            }
        }
        if (n > 0) {
            firsts.flip();
            counts.flip();
            bases.flip();
            issueCpu(firsts, counts, bases, n, maxQ);
        }
    }

    private void issueCpu(IntBuffer f, IntBuffer c, IntBuffer b, int n, int maxQ) {
        if (indexed && cpuIndexed) {
            try {
                GL20.glUniform1i(uIndexed, 1);
                Indexed.ensure(maxQ);
                Indexed.multiDraw(GL11.GL_TRIANGLES, c, b, n);
                return;
            } catch (Throwable t) {
                cpuIndexed = false;
                dev.apex.Apex.LOG.warn(
                        "terrain: indexed drawing failed ({}); the CPU path draws 6 vertices per quad",
                        t.toString());
            }
        }
        GL20.glUniform1i(uIndexed, 0);
        GL14.glMultiDrawArrays(GL11.GL_TRIANGLES, f, c);
    }

    private int compactIdleUntil;
    private final int[] fragStats = new int[5];

    private static final int COMPACT_MOVES = 2;

    private void compactStep() {
        final long now = System.nanoTime();
        if (frame < compactIdleUntil
                || now - compactAt < 50_000_000L
                || arena.fragmentation(fragStats)[1] <= 1) {
            return;
        }
        compactAt = now;
        int moved = 0;
        for (int round = 0; round < COMPACT_MOVES; round++) {
            Sect top = null;
            for (int i = 0, m = live.size(); i < m; i++) {
                final Sect s = live.get(i);
                if (s.page >= 0
                        && s.twin == null
                        && !s.dead
                        && s.state == READY
                        && (top == null || s.page > top.page)
                        && (compactSkip < 0 || s.page < compactSkip)) {
                    top = s;
                }
            }
            if (top == null) {
                break;
            }
            final int at = arena.relocate(top.page, top.quads);
            if (at < 0) {
                compactSkip = top.page;
                continue;
            }
            top.page = at;
            pageVer++;
            tuplesDirty = true;
            moved++;
        }
        if (moved == 0) {
            compactIdleUntil = frame + 120;
            compactSkip = -1;
        }
    }

    private int compactSkip = -1;

    private void drawTranslucent(
            double x,
            double y,
            double z,
            FloatBuffer mv,
            FloatBuffer proj,
            int ix,
            int iy,
            int iz,
            float fx,
            float fy,
            float fz,
            int fogMode) {
        final int m = live.size();
        if (drawKeyBuf.length < m) {
            drawKeyBuf = new long[Integer.highestOneBit(m) << 1];
        }
        final long[] key = drawKeyBuf;
        int n = 0;
        for (int i = 0; i < m; i++) {
            final Sect s = live.get(i);
            if (s.transCount == 0 || !reached(s)) continue;
            final float ox = (float) (s.cx * 16 - x),
                    oy = (float) (s.cy * 16 - y),
                    oz = (float) (s.cz * 16 - z);
            if (!box(ox, oy, oz)) continue;
            final float dx = ox + 8, dy = oy + 8, dz = oz + 8;
            key[n++] = (long) Float.floatToIntBits(dx * dx + dy * dy + dz * dz) << 32 | i;
        }
        if (n == 0) return;
        ensure(n + 8);
        firsts.clear();
        counts.clear();
        Arrays.sort(key, 0, n);
        for (int k = n - 1; k >= 0; k--) {
            final Sect s = live.get((int) key[k]);
            firsts.put((s.page * Arena.PAGE_QUADS + s.first[TRANS]) * 6);
            counts.put(s.transCount * 6);
        }
        firsts.flip();
        counts.flip();
        GL14.glMultiDrawArrays(GL11.GL_TRIANGLES, firsts, counts);
    }

    private static float sq(float v) {
        return v * v;
    }

    private boolean pathCpu, gpuLean = true;
    private int tuneIdx, tunePhase;
    private long tuneLast, tuneUntil, tuneSum;
    private int tuneN;

    private void tuneSet(int m) {
        pathCpu = m == 2;
        gpuLean = m == 1;
    }

    private void pathTune() {
        final long now = System.nanoTime();
        final long dt = tuneLast == 0L ? 0L : now - tuneLast;
        tuneLast = now;
        if (!gpuReady || gpuDead) {
            tunePhase = 0;
            tuneUntil = 0L;
            return;
        }
        if (tuneUntil == 0L) {
            tuneIdx = 1;
            tuneStep = 0;
            tuneAcc[1] = tuneAcc[2] = 0L;
            tuneCnt[1] = tuneCnt[2] = 0;
            tuneSet(1);
            tunePhase = 1;
            tuneUntil = now + 300_000_000L;
            return;
        }
        if (tunePhase == 2 && dt > 0L && dt < 100_000_000L) {
            tuneSum += dt;
            tuneN++;
        }
        if (now < tuneUntil) {
            return;
        }
        if (tunePhase == 1) {
            tunePhase = 2;
            tuneSum = 0L;
            tuneN = 0;
            tuneUntil = now + 1_000_000_000L;
        } else if (tunePhase == 2) {
            tuneAcc[tuneIdx] += tuneSum;
            tuneCnt[tuneIdx] += tuneN;
            if (++tuneStep < 4) {
                tuneIdx = 3 - tuneIdx;
                tuneSet(tuneIdx);
                tunePhase = 1;
                tuneUntil = now + 300_000_000L;
            } else {
                final double lean =
                        tuneCnt[1] > 60 ? (double) tuneAcc[1] / tuneCnt[1] / 1.0e6 : Double.NaN;
                final double cpu =
                        tuneCnt[2] > 60 ? (double) tuneAcc[2] / tuneCnt[2] / 1.0e6 : Double.NaN;
                int best = tuneChosen;
                if (Double.isNaN(lean) || Double.isNaN(cpu)) {
                    best = 1;
                } else if (tuneChosen == 1 && cpu < lean * 0.93) {
                    best = 2;
                } else if (tuneChosen == 2 && lean < cpu * 0.93) {
                    best = 1;
                }
                tuneChosen = best;
                tuneSet(best);
                tunePhase = 3;
                tuneUntil = now + 60_000_000_000L;
            }
        } else {
            tuneUntil = 0L;
        }
    }

    private int tuneChosen = 1, tuneStep;
    private final long[] tuneAcc = new long[3];
    private final int[] tuneCnt = new int[3];

    private static void multiply(FloatBuffer a, FloatBuffer b, float[] out) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float s = 0;
                for (int k = 0; k < 4; k++) {
                    s += a.get(a.position() + k * 4 + r) * b.get(b.position() + c * 4 + k);
                }
                out[c * 4 + r] = s;
            }
        }
    }

    private void extractPlanes(float[] m) {
        for (int i = 0; i < 3; i++) {
            for (int s = 0; s < 2; s++) {
                final float sign = s == 0 ? 1.0F : -1.0F;
                final int p = (i * 2 + s) * 4;
                planes[p] = m[3] + sign * m[i];
                planes[p + 1] = m[7] + sign * m[4 + i];
                planes[p + 2] = m[11] + sign * m[8 + i];
                planes[p + 3] = m[15] + sign * m[12 + i];
            }
        }
    }

    public void blockEntities(java.util.function.Consumer<Object> out) {
        final boolean planesOk = planesFrame != 0 && drawFrame - planesFrame <= 1;
        for (int i = 0, m = beSects.size(); i < m; i++) {
            final Sect s = beSects.get(i);
            if (planesOk
                    && !box(
                            (float) (s.cx * 16 - planeX),
                            (float) (s.cy * 16 - planeY),
                            (float) (s.cz * 16 - planeZ))) {
                continue;
            }
            if (!seenNear(s)) {
                continue;
            }
            for (final Object o : s.blockEntities) {
                out.accept(o);
            }
        }
    }

    private boolean seenNear(Sect s) {
        if ((!gpuDrawn) || visReads < 3) {
            return true;
        }
        final double dx = s.cx * 16 + 8 - camX,
                dy = s.cy * 16 + 8 - camY,
                dz = s.cz * 16 + 8 - camZ;
        if (dx * dx + dy * dy + dz * dz < 24.0 * 24.0) {
            return true;
        }
        if (seen(s)) {
            s.beHidden = 0;
            return true;
        }
        if (s.beHidden == 0) {
            s.beHidden = frame;
        }
        return frame - s.beHidden < 20;
    }

    public String debug() {
        int drawn = 0;
        long tris = 0;
        for (int i = 0, m = live.size(); i < m; i++) {
            final Sect s = live.get(i);
            if (reached(s) && (!gpuDrawn || seen(s))) {
                drawn++;
                tris += 2L * s.quads;
            }
        }
        final String path =
                gpuDrawn
                        ? (compact
                                ? "GPU frustum + Hi-Z, counted indirect draw"
                                : "GPU frustum + Hi-Z, indirect draw")
                        : "CPU multi-draw";
        return "Nyxel terrain: "
                + drawn
                + "/"
                + live.size()
                + " sections drawn, "
                + (queue.size() + snapsLeft)
                + " queued, "
                + (tris / 1000L)
                + "k tris, arena "
                + (arena == null ? 0 : arena.usedPages() * Arena.PAGE_BYTES >> 20)
                + "/"
                + (arena == null ? 0 : arena.bytes() >> 20)
                + " MB, "
                + workers.length
                + " mesh threads, "
                + path
                + (", caves " + floodCulled + " out");
    }

    public int pending() {
        return queue.size() + done.size() + ready.size();
    }

    public static final class Snap {
        public static final int STRIDE = 6 + 42;
        public int vertTex, pageTex, n;

        public void acquire() {
            owner.arena.pin();
        }

        public void release() {
            owner.arena.unpin();
        }

        public int[] data;
        int epoch;
        Terrain owner;
    }

    private Snap snap;

    public Snap snapshot() {
        if (arena == null) {
            return null;
        }
        final Snap old = snap;
        if (old != null
                && old.epoch == epoch
                && old.owner == this
                && old.vertTex == arena.vertTex
                && old.pageTex == arena.pageTex) {
            return old;
        }
        final Snap n = new Snap();
        n.owner = this;
        n.epoch = epoch;
        n.vertTex = arena.vertTex;
        n.pageTex = arena.pageTex;
        n.data = new int[live.size() * Snap.STRIDE];
        int k = 0;
        for (int i = 0, m = live.size(); i < m; i++) {
            final Sect s = live.get(i);
            if (s.page < 0 || s.first == null) {
                continue;
            }
            final int o = k * Snap.STRIDE;
            n.data[o] = s.cx;
            n.data[o + 1] = s.cy;
            n.data[o + 2] = s.cz;
            n.data[o + 3] = s.page;
            n.data[o + 4] = s.first[TRANS];
            n.data[o + 5] = s.transCount;
            System.arraycopy(s.first, 0, n.data, o + 6, 21);
            System.arraycopy(s.count, 0, n.data, o + 27, 21);
            k++;
        }
        n.n = k;
        snap = n;
        return n;
    }

    private void dropVisRingSafe() {
        try {
            dropVisRing(true);
        } catch (Throwable ignored) {
        }
    }

    public void close() {
        running = false;
        floodStop = true;
        if (floodThread != null) {
            java.util.concurrent.locks.LockSupport.unpark(floodThread);
            floodThread = null;
        }
        for (final Thread t : workers) {
            t.interrupt();
        }
        queue.clear();
        done.clear();
        ready.clear();
        dropVisRingSafe();
        if (mesher != null) {
            mesher.delete();
            mesher = null;
        }
        if (arena != null) {
            arena.delete();
        }
        Indexed.delete();
        if (program != 0) {
            GL20.glDeleteProgram(progCut[0]);
            if (progSolid[0] != progCut[0]) {
                GL20.glDeleteProgram(progSolid[0]);
            }
            dev.apex.gl.Del.vao(vao);
            dev.apex.gl.Del.buffer(noMipVbo);
        }
        if (sortProg != 0) {
            GL20.glDeleteProgram(sortProg);
            dev.apex.gl.Del.buffer(sortSectBuf);
            dev.apex.gl.Del.buffer(sortIdxBuf);
            sortProg = 0;
        }
        if (cullProg != 0) {
            GL20.glDeleteProgram(cullProg);
            GL20.glDeleteProgram(reduceProg);
            for (int i = 0; i < 3; i++) {
                dev.apex.gl.Del.buffer(tupBuf[i]);
                dev.apex.gl.Del.buffer(cmdBuf[i]);
            }
            dev.apex.gl.Del.buffer(originBuf);
            dev.apex.gl.Del.buffer(visA);
            dev.apex.gl.Del.buffer(visB);
            dev.apex.gl.Del.buffer(countBuf);
            dev.apex.gl.Del.buffer(statsBuf);
            if (occProg != 0) {
                GL20.glDeleteProgram(occProg);
                dev.apex.gl.Del.buffer(occBuf);
                dev.apex.gl.Del.vao(occVao);
            }
            Arrays.fill(tupStage, null);
        }
        if (depthTex != 0) {
            dev.apex.gl.Del.texture(depthTex);
            dev.apex.gl.Del.texture(hzTex);
        }
        epoch++;
    }

    // ---- measuring (/nyxelbench): terrain GPU time from timestamp queries, read three frames
    // late; nothing exists while idle

    private GpuTimer timer;
    private boolean timing, timerFailed;
    private int timeStart;
    private float gpuMsLast = Float.NaN;

    /** Starts or stops timing the terrain draws on the GPU. */
    public void timing(boolean on) {
        if (on && timer == null && !timerFailed && GpuTimer.supported()) {
            try {
                timer = new GpuTimer();
            } catch (RuntimeException t) {
                timerFailed = true;
                dev.apex.Apex.LOG.info("terrain: GPU timing is not available ({})", t.toString());
            }
        }
        timing = on && timer != null;
        timeStart = frame;
        gpuMsLast = Float.NaN;
    }

    public boolean gpuTimingAvailable() {
        return timing;
    }

    private void timerFrame() {
        if (!timing) {
            return;
        }
        final int n = frame - timeStart;
        if (n > 0 && n - 1 < GpuTimer.FRAMES) {
            gpuMsLast = timer.finish(n - 1);
        }
        if (n < GpuTimer.FRAMES) {
            timer.begin(n);
        } else {
            timing = false;
        }
    }

    /** Terrain GPU time of a recent frame in ms (about three frames old), NaN when not known. */
    public float gpuMs() {
        return gpuMsLast;
    }
}
