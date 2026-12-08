package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.terrain.Tap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

final class VoxelWorld {
    private VoxelWorld() {}

    static final int W = 48, H = 16, WB = W * 16;
    static final int BX = 32, BY = 16, BZ = 16, SLOTS = BX * BY * BZ;
    static final int MAT_MAX = 4096;
    static final int MAT_TEXELS = 27;
    static final int KIND_CUBE = 0, KIND_BOX = 1, KIND_CROSS = 2, KIND_LIQUID = 3;
    static final int TINT_NONE = 0,
            TINT_GRASS = 1,
            TINT_FOLIAGE = 2,
            TINT_WATER = 3,
            TINT_CONST = 4;
    static final int MF_TRANSLUCENT = 1, MF_CULL_SAME = 2, MF_LIQUID = 4;
    static final int LF_ON = 1, LF_TINT = 2, LF_CUTOUT = 4, LF_NOMIP = 8;

    static final class Brick {
        final int slot, seq;
        final int[] cells;

        Brick(int slot, int seq, int[] cells) {
            this.slot = slot;
            this.seq = seq;
            this.cells = cells;
        }
    }

    static final class Tint {
        final int x0, z0;
        final int[] grass = new int[256], foliage = new int[256], water = new int[256];

        Tint(int x0, int z0) {
            this.x0 = x0;
            this.z0 = z0;
        }
    }

    static final class Index {
        final int[] ind;
        final int seq, sx0, sz0, version;

        Index(int[] ind, int seq, int sx0, int sz0, int version) {
            this.ind = ind;
            this.seq = seq;
            this.sx0 = sx0;
            this.sz0 = sz0;
            this.version = version;
        }
    }

    static final ConcurrentLinkedQueue<Brick> BRICKS = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<Tint> TINTS = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<Brick> GAME_BRICKS = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<Tint> GAME_TINTS = new ConcurrentLinkedQueue<>();
    static volatile long gameSync;
    static volatile int gameIndexVersion = -1;
    static volatile boolean requestReset;
    static volatile int epoch;

    static boolean gameOn() {
        final long g = gameSync;
        return g != 0L && System.nanoTime() - g < 1_000_000_000L;
    }

    static volatile Index index;
    static final float[] mats = new float[MAT_MAX * MAT_TEXELS * 4];
    static volatile int matCount = 1;
    static volatile int gpuIndexVersion = -1;
    static volatile long lastSync;
    static volatile int dirtyLeft;

    private static final IdentityHashMap<Object, Integer> MAT_OF = new IdentityHashMap<>();
    private static final IdentityHashMap<Object, int[]> LIQ_OF = new IdentityHashMap<>();
    private static final HashMap<Long, Integer> SLOT_OF = new HashMap<>();
    private static final ArrayDeque<Integer> FREE = new ArrayDeque<>();
    private static final ArrayList<Integer> FREED = new ArrayList<>();
    private static int freedVersion = -1;
    private static final HashSet<Long> DIRTY = new HashSet<>();
    private static final int[] ind = new int[W * H * W];
    private static int sx0 = Integer.MIN_VALUE, sz0, seq, version;
    private static boolean indDirty;
    private static Object curWorld;
    private static Thread worker;
    private static volatile Object jobWorld;
    private static volatile int jobX, jobY, jobZ, jobRd = 8;
    private static boolean failed, said, fullSaid;

    static {
        for (int i = 0; i < SLOTS; i++) {
            FREE.add(i);
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFL) << 42 | ((long) z & 0x3FFFFFL) << 20 | (y & 0xFFFFF);
    }

    private static int kx(long k) {
        return (int) (k >> 42);
    }

    private static int kz(long k) {
        return (int) (k << 22 >> 42);
    }

    private static int ky(long k) {
        return (int) (k & 0xFFFFF);
    }

    static void frame(net.minecraft.client.Minecraft mc, double camX, double camY, double camZ) {
        if (failed || mc.world == null) {
            return;
        }
        jobWorld = mc.world;
        jobRd = Math.max(2, Math.min(VoxelWorld.W / 2 - 1, mc.options.viewDistance));
        jobX = (int) Math.floor(camX);
        jobY = (int) Math.floor(camY);
        jobZ = (int) Math.floor(camZ);
        if (worker == null) {
            Tap.sectionsWanted = true;
            worker = new Thread(VoxelWorld::loop, "Nyxel-Voxel");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY + 1);
            worker.start();
        }
    }

    static int originX(Index i) {
        return i.sx0 * 16;
    }

    static int originZ(Index i) {
        return i.sz0 * 16;
    }

    private static void loop() {
        while (true) {
            try {
                if (!round()) {
                    java.util.concurrent.locks.LockSupport.parkNanos(20_000_000L);
                }
            } catch (Throwable t) {
                if (!said) {
                    said = true;
                    Apex.LOG.warn("Voxel world: a round failed (it goes on)", t);
                }
                java.util.concurrent.locks.LockSupport.parkNanos(100_000_000L);
            }
        }
    }

    private static void clearAll() {
        Tap.SECTIONS.clear();
        BRICKS.clear();
        TINTS.clear();
        GAME_BRICKS.clear();
        GAME_TINTS.clear();
        resetAll();
        index = null;
    }

    private static void resetAll() {
        SLOT_OF.clear();
        FREE.clear();
        FREED.clear();
        for (int i = 0; i < SLOTS; i++) {
            FREE.add(i);
        }
        DIRTY.clear();
        java.util.Arrays.fill(ind, 0);
        sx0 = Integer.MIN_VALUE;
        indDirty = true;
    }

    private static boolean round() {
        final Object wo = jobWorld;
        if (!(wo instanceof net.minecraft.client.world.ClientWorld)) {
            return false;
        }
        final net.minecraft.client.world.ClientWorld w =
                (net.minecraft.client.world.ClientWorld) wo;
        if (lastSync != 0L && System.nanoTime() - lastSync > 3_000_000_000L) {
            if (Tap.sectionsWanted) {
                Tap.sectionsWanted = false;
                clearAll();
                curWorld = null;
                epoch++;
            }
            return false;
        }
        Tap.sectionsWanted = true;
        if (w != curWorld || requestReset) {
            requestReset = false;
            curWorld = w;
            clearAll();
            epoch++;
        }
        if (!FREED.isEmpty()
                && gpuIndexVersion >= freedVersion
                && (!gameOn() || gameIndexVersion >= freedVersion)) {
            FREE.addAll(FREED);
            FREED.clear();
        }
        final int csx = jobX >> 4, csz = jobZ >> 4;
        if (sx0 == Integer.MIN_VALUE
                || Math.abs(csx - (sx0 + W / 2)) > 6
                || Math.abs(csz - (sz0 + W / 2)) > 6) {
            recenter(w, csx - W / 2, csz - W / 2);
        }
        for (int n = 0; n < 4096; n++) {
            final int[] e = Tap.SECTIONS.poll();
            if (e == null) {
                break;
            }
            if (inside(e[0], e[2]) && e[1] >= 0 && e[1] < H) {
                DIRTY.add(key(e[0], e[1], e[2]));
            }
        }
        if (BRICKS.size() > 2048 || gameOn() && GAME_BRICKS.size() > 2048) {
            publish();
            return false;
        }
        boolean did = false;
        if (!DIRTY.isEmpty()) {
            final long[] ks = new long[DIRTY.size()];
            int k = 0;
            for (long x : DIRTY) {
                ks[k++] = x;
            }
            final int cy = jobY >> 4;
            final long[] d = new long[ks.length];
            for (int i = 0; i < ks.length; i++) {
                final long dx = kx(ks[i]) - csx, dy = ky(ks[i]) - cy, dz = kz(ks[i]) - csz;
                d[i] = (dx * dx + dy * dy * 4 + dz * dz) << 32 | i;
            }
            java.util.Arrays.sort(d);
            final HashSet<Long> cols = new HashSet<>();
            final int todo = Math.min(48, d.length);
            for (int i = 0; i < todo; i++) {
                final long kk = ks[(int) (d[i] & 0xFFFFFFFFL)];
                DIRTY.remove(kk);
                final int x = kx(kk), y = ky(kk), z = kz(kk);
                buildSection(w, x, y, z);
                if (cols.add(key(x, 0, z))) {
                    tints(w, x, z);
                }
            }
            did = true;
        }
        dirtyLeft = DIRTY.size();
        publish();
        return did;
    }

    private static net.minecraft.world.chunk.WorldChunk loaded(
            net.minecraft.client.world.ClientWorld w, int cx, int cz) {
        final net.minecraft.world.chunk.WorldChunk ch = w.getChunkAt(cx, cz);
        return ch == null || ch.isEmpty() ? null : ch;
    }

    private static boolean inside(int sx, int sz) {
        return sx >= sx0 && sx < sx0 + W && sz >= sz0 && sz < sz0 + W;
    }

    private static int indexOf(int sx, int sy, int sz) {
        return ((sz - sz0) * H + sy) * W + (sx - sx0);
    }

    private static void recenter(net.minecraft.client.world.ClientWorld w, int nx0, int nz0) {
        final int ox0 = sx0, oz0 = sz0;
        final boolean first = ox0 == Integer.MIN_VALUE;
        final java.util.Iterator<java.util.Map.Entry<Long, Integer>> it =
                SLOT_OF.entrySet().iterator();
        while (it.hasNext()) {
            final java.util.Map.Entry<Long, Integer> e = it.next();
            final int x = kx(e.getKey()), z = kz(e.getKey());
            if (x < nx0 || x >= nx0 + W || z < nz0 || z >= nz0 + W) {
                FREED.add(e.getValue());
                freedVersion = version + 1;
                it.remove();
            }
        }
        DIRTY.removeIf(k -> kx(k) < nx0 || kx(k) >= nx0 + W || kz(k) < nz0 || kz(k) >= nz0 + W);
        sx0 = nx0;
        sz0 = nz0;
        java.util.Arrays.fill(ind, 0);
        for (java.util.Map.Entry<Long, Integer> e : SLOT_OF.entrySet()) {
            final long k = e.getKey();
            ind[indexOf(kx(k), ky(k), kz(k))] = e.getValue() + 1;
        }
        final int ccx = jobX >> 4, ccz = jobZ >> 4, rd = jobRd + 1;
        for (int z = Math.max(nz0, ccz - rd); z < Math.min(nz0 + W, ccz + rd + 1); z++) {
            for (int x = Math.max(nx0, ccx - rd); x < Math.min(nx0 + W, ccx + rd + 1); x++) {
                if (!first && x >= ox0 && x < ox0 + W && z >= oz0 && z < oz0 + W) {
                    continue;
                }
                if (loaded(w, x, z) != null) {
                    for (int y = 0; y < H; y++) {
                        DIRTY.add(key(x, y, z));
                    }
                }
            }
        }
        indDirty = true;
    }

    private static void publish() {
        if (!indDirty) {
            return;
        }
        indDirty = false;
        version++;
        index = new Index(ind.clone(), seq, sx0, sz0, version);
    }

    private static void freeSlot(long k) {
        final Integer s = SLOT_OF.remove(k);
        if (s != null) {
            FREED.add(s);
            freedVersion = version + 1;
        }
    }

    private static void clearSlot(long k, int ii) {
        freeSlot(k);
        if (ind[ii] != 0) {
            ind[ii] = 0;
            indDirty = true;
        }
    }

    private static void buildSection(
            net.minecraft.client.world.ClientWorld w, int sx, int sy, int sz) {
        final long k = key(sx, sy, sz);
        final int ii = indexOf(sx, sy, sz);
        final net.minecraft.util.math.BlockPos.Mutable p =
                new net.minecraft.util.math.BlockPos.Mutable();
        final net.minecraft.world.chunk.WorldChunk ch = loaded(w, sx, sz);
        boolean air = ch == null;
        if (!air) {
            final net.minecraft.world.chunk.WorldChunkSection[] secs = ch.getSections();
            final net.minecraft.world.chunk.WorldChunkSection sec =
                    secs != null && sy < secs.length ? secs[sy] : null;
            air = (sec == null || sec.isEmpty()) && sy * 16 > ch.getHighestSectionOffset();
        }
        if (air) {
            clearSlot(k, ii);
            return;
        }
        final net.minecraft.client.render.block.BlockRenderDispatcher br =
                net.minecraft.client.Minecraft.getInstance().getBlockRenderDispatcher();
        final int[] c = new int[4096];
        boolean any = false;
        final int bx = sx * 16, by = sy * 16, bz = sz * 16;
        for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    p.set(bx + x, by + y, bz + z);
                    final net.minecraft.block.state.BlockState st = w.getBlockState(p);
                    final int lc = w.getLightColor(p, 0);
                    final int light = (lc >> 4 & 15) | (lc >> 20 & 15) << 4;
                    int m = 0;
                    boolean opaque = false;
                    if (st != null && st.getBlock().getRenderType() != -1) {
                        m = mat(st, w, p, br);
                        opaque =
                                m != 0
                                        && st.getBlock().isOpaqueCube()
                                        && st.getBlock().isFullCube();
                    }
                    c[(z * 16 + y) * 16 + x] = m | light << 16 | (opaque ? 1 << 24 : 0);
                    any |= m != 0 || light != 0xF0;
                }
            }
        }
        if (!any) {
            clearSlot(k, ii);
            return;
        }
        Integer slot = SLOT_OF.get(k);
        if (slot == null) {
            slot = FREE.poll();
            if (slot == null) {
                if (!fullSaid) {
                    fullSaid = true;
                    Apex.LOG.warn(
                            "Voxel world: all {} bricks in use; sections further out stay out",
                            SLOTS);
                }
                return;
            }
            SLOT_OF.put(k, slot);
        }
        seq++;
        final Brick nb = new Brick(slot, seq, c);
        BRICKS.add(nb);
        if (gameOn()) {
            GAME_BRICKS.add(nb);
        }
        ind[ii] = slot + 1;
        indDirty = true;
    }

    private static int rgba(int rgb) {
        return 0xFF000000 | (rgb & 255) << 16 | (rgb >> 8 & 255) << 8 | (rgb >> 16 & 255);
    }

    private static void tints(net.minecraft.client.world.ClientWorld w, int sx, int sz) {
        final Tint t = new Tint(sx * 16, sz * 16);
        final net.minecraft.util.math.BlockPos.Mutable p =
                new net.minecraft.util.math.BlockPos.Mutable();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                p.set(sx * 16 + x, 64, sz * 16 + z);
                final int i = z * 16 + x;
                t.grass[i] = rgba(net.minecraft.client.world.color.BiomeColors.getGrassColor(w, p));
                t.foliage[i] =
                        rgba(net.minecraft.client.world.color.BiomeColors.getFoliageColor(w, p));
                t.water[i] = rgba(net.minecraft.client.world.color.BiomeColors.getWaterColor(w, p));
            }
        }
        TINTS.add(t);
        if (gameOn()) {
            GAME_TINTS.add(t);
        }
    }

    private static int mat(
            net.minecraft.block.state.BlockState st,
            net.minecraft.client.world.ClientWorld w,
            net.minecraft.util.math.BlockPos p,
            net.minecraft.client.render.block.BlockRenderDispatcher br) {
        final net.minecraft.block.Block b = st.getBlock();
        final int rt = b.getRenderType();
        try {
            if (rt == 1) {
                final boolean full =
                        w.getBlockState(p.up()).getBlock().getMaterial() == b.getMaterial();
                int[] two = LIQ_OF.get(st);
                if (two == null) {
                    two = new int[] {-1, -1};
                    LIQ_OF.put(st, two);
                }
                final int j = full ? 1 : 0;
                if (two[j] < 0) {
                    two[j] = makeLiquid(b, st, full);
                }
                return two[j];
            }
            if (rt != 3) {
                return 0;
            }
            final net.minecraft.client.resource.model.BakedModel model = br.getModel(st, w, p);
            if (model == null) {
                return 0;
            }
            final Integer known = MAT_OF.get(model);
            if (known != null) {
                return known;
            }
            int m;
            try {
                m = makeModel(b, model, w, p);
            } catch (Throwable t) {
                m = 0;
            }
            MAT_OF.put(model, m);
            return m;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static float px(int[] v, int k, int c) {
        return Float.intBitsToFloat(v[k * (v.length / 4) + c]);
    }

    private static int flatAxis(int[] v) {
        for (int c = 0; c < 3; c++) {
            final float a = px(v, 0, c);
            boolean same = true;
            for (int k = 1; k < 4; k++) {
                same &= Math.abs(px(v, k, c) - a) < 1.0e-4F;
            }
            if (same) {
                return c;
            }
        }
        return -1;
    }

    private static int makeModel(
            net.minecraft.block.Block b,
            net.minecraft.client.resource.model.BakedModel model,
            net.minecraft.client.world.ClientWorld w,
            net.minecraft.util.math.BlockPos p) {
        if (matCount >= MAT_MAX) {
            return 0;
        }
        final java.util.List<net.minecraft.client.resource.model.BakedQuad> all = new ArrayList<>();
        for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.values()) {
            final java.util.List<net.minecraft.client.resource.model.BakedQuad> q =
                    model.getQuads(d);
            if (q != null) {
                all.addAll(q);
            }
        }
        final java.util.List<net.minecraft.client.resource.model.BakedQuad> gen = model.getQuads();
        if (gen != null) {
            all.addAll(gen);
        }
        if (all.isEmpty()) {
            return 0;
        }
        final net.minecraft.client.render.block.BlockLayer layer = b.getRenderLayer();
        final boolean translucent =
                layer == net.minecraft.client.render.block.BlockLayer.TRANSLUCENT;
        final int lflags =
                LF_ON
                        | (layer != net.minecraft.client.render.block.BlockLayer.SOLID
                                        && !translucent
                                ? LF_CUTOUT
                                : 0)
                        | (layer == net.minecraft.client.render.block.BlockLayer.CUTOUT
                                ? LF_NOMIP
                                : 0);
        final float[] out = new float[MAT_TEXELS * 4];
        boolean tinted = false;
        final java.util.List<net.minecraft.client.resource.model.BakedQuad>
                flat = new ArrayList<>(),
                diag = new ArrayList<>();
        for (net.minecraft.client.resource.model.BakedQuad q : all) {
            final int[] v = q.getVertices();
            if (v == null || v.length < 28) {
                continue;
            }
            (flatAxis(v) >= 0 ? flat : diag).add(q);
        }
        int kind;
        float mnx = 1, mny = 1, mnz = 1, mxx = 0, mxy = 0, mxz = 0;
        if (flat.isEmpty() && !diag.isEmpty()) {
            kind = KIND_CROSS;
            final int[] used = new int[2];
            for (net.minecraft.client.resource.model.BakedQuad q : diag) {
                final int[] v = q.getVertices();
                boolean p1 = true, p2 = true;
                for (int k = 0; k < 4; k++) {
                    p1 &= Math.abs(px(v, k, 0) - px(v, k, 2)) < 1.0e-3F;
                    p2 &= Math.abs(px(v, k, 0) + px(v, k, 2) - 1.0F) < 1.0e-3F;
                }
                final int slot = p1 ? 0 : p2 ? 1 : -1;
                if (slot < 0 || used[slot] >= 2) {
                    continue;
                }
                final float[] a = affine(v, 0, 1);
                if (a == null) {
                    continue;
                }
                put(out, slot, used[slot], a, lflags | (q.hasTint() ? LF_TINT : 0));
                tinted |= q.hasTint();
                used[slot]++;
            }
            if (used[0] + used[1] == 0) {
                return 0;
            }
            mnx = mny = mnz = 0;
            mxx = mxy = mxz = 1;
        } else {
            for (net.minecraft.client.resource.model.BakedQuad q : flat) {
                final int[] v = q.getVertices();
                for (int k = 0; k < 4; k++) {
                    mnx = Math.min(mnx, px(v, k, 0));
                    mny = Math.min(mny, px(v, k, 1));
                    mnz = Math.min(mnz, px(v, k, 2));
                    mxx = Math.max(mxx, px(v, k, 0));
                    mxy = Math.max(mxy, px(v, k, 1));
                    mxz = Math.max(mxz, px(v, k, 2));
                }
            }
            mnx = Math.max(0, mnx);
            mny = Math.max(0, mny);
            mnz = Math.max(0, mnz);
            mxx = Math.min(1, mxx);
            mxy = Math.min(1, mxy);
            mxz = Math.min(1, mxz);
            final float thin = 1.0F / 64.0F;
            if (mxy - mny < 1.0e-3F) {
                if (mny > 0.5F) {
                    mny = mxy - thin;
                } else {
                    mxy = mny + thin;
                }
            }
            if (mxx - mnx < 1.0e-3F) {
                if (mnx > 0.5F) {
                    mnx = mxx - thin;
                } else {
                    mxx = mnx + thin;
                }
            }
            if (mxz - mnz < 1.0e-3F) {
                if (mnz > 0.5F) {
                    mnz = mxz - thin;
                } else {
                    mxz = mnz + thin;
                }
            }
            final boolean unit =
                    mnx < 1.0e-3F
                            && mny < 1.0e-3F
                            && mnz < 1.0e-3F
                            && mxx > 0.999F
                            && mxy > 0.999F
                            && mxz > 0.999F;
            kind = unit && b.isFullCube() ? KIND_CUBE : KIND_BOX;
            final float[] bmin = {mnx, mny, mnz}, bmax = {mxx, mxy, mxz};
            final net.minecraft.util.math.Direction[] dirs =
                    net.minecraft.util.math.Direction.values();
            for (int f = 0; f < 6; f++) {
                final int ax = f <= 1 ? 1 : f <= 3 ? 2 : 0;
                final float plane = (f & 1) == 0 ? bmin[ax] : bmax[ax];
                int l = 0;
                for (int pass = 0; pass < 2 && l == 0; pass++) {
                    for (net.minecraft.client.resource.model.BakedQuad q : flat) {
                        if (l >= 2) {
                            break;
                        }
                        if (q.getFace() != dirs[f]) {
                            continue;
                        }
                        final int[] v = q.getVertices();
                        if (flatAxis(v) != ax
                                || pass == 0 && Math.abs(px(v, 0, ax) - plane) > 1.0e-3F) {
                            continue;
                        }
                        final float[] a = affine(v, f >= 4 ? 2 : 0, f >= 4 ? 1 : f <= 1 ? 2 : 1);
                        if (a == null) {
                            continue;
                        }
                        put(out, f, l, a, lflags | (q.hasTint() ? LF_TINT : 0));
                        tinted |= q.hasTint();
                        l++;
                    }
                }
            }
        }
        int tintKind = TINT_NONE;
        int tconst = 0xFFFFFF;
        if (tinted) {
            final int col = b.getColor(w, p, 0) & 0xFFFFFF;
            if (col
                    == (net.minecraft.client.world.color.BiomeColors.getGrassColor(w, p)
                            & 0xFFFFFF)) {
                tintKind = TINT_GRASS;
            } else if (col
                    == (net.minecraft.client.world.color.BiomeColors.getFoliageColor(w, p)
                            & 0xFFFFFF)) {
                tintKind = TINT_FOLIAGE;
            } else {
                tintKind = TINT_CONST;
                tconst = col;
            }
        }
        final net.minecraft.block.material.Material mt = b.getMaterial();
        final int mf =
                (translucent ? MF_TRANSLUCENT : 0)
                        | (translucent
                                        || mt == net.minecraft.block.material.Material.GLASS
                                        || mt == net.minecraft.block.material.Material.ICE
                                ? MF_CULL_SAME
                                : 0);
        return commit(out, kind, mnx, mny, mnz, mxx, mxy, mxz, tintKind, tconst, mf);
    }

    private static void put(float[] out, int f, int l, float[] a, int flags) {
        final int o = (f * 2 + l) * 8;
        System.arraycopy(a, 0, out, o, 7);
        out[o + 7] = flags;
    }

    private static int commit(
            float[] out,
            int kind,
            float mnx,
            float mny,
            float mnz,
            float mxx,
            float mxy,
            float mxz,
            int tintKind,
            int tconst,
            int mf) {
        if (matCount >= MAT_MAX) {
            return 0;
        }
        out[24 * 4] = mnx;
        out[24 * 4 + 1] = mny;
        out[24 * 4 + 2] = mnz;
        out[24 * 4 + 3] = kind;
        out[25 * 4] = mxx;
        out[25 * 4 + 1] = mxy;
        out[25 * 4 + 2] = mxz;
        out[25 * 4 + 3] = tintKind;
        out[26 * 4] = (tconst >> 16 & 255) / 255.0F;
        out[26 * 4 + 1] = (tconst >> 8 & 255) / 255.0F;
        out[26 * 4 + 2] = (tconst & 255) / 255.0F;
        out[26 * 4 + 3] = mf;
        final int m = matCount;
        System.arraycopy(out, 0, mats, m * MAT_TEXELS * 4, out.length);
        matCount = m + 1;
        return m;
    }

    private static int makeLiquid(
            net.minecraft.block.Block b, net.minecraft.block.state.BlockState st, boolean full) {
        final boolean water = b.getMaterial() == net.minecraft.block.material.Material.WATER;
        final net.minecraft.client.render.texture.TextureAtlasSprite sp =
                net.minecraft.client.Minecraft.getInstance()
                        .getBlocksAtlas()
                        .getSprite(
                                water
                                        ? "minecraft:blocks/water_still"
                                        : "minecraft:blocks/lava_still");
        if (sp == null) {
            return 0;
        }
        final int level = st.get(net.minecraft.block.LiquidBlock.LEVEL);
        final float h = full ? 1.0F : 1.0F - net.minecraft.block.LiquidBlock.getHeightLoss(level);
        final float u0 = sp.getUMin(),
                du = sp.getUMax() - sp.getUMin(),
                v0 = sp.getVMin(),
                dv = sp.getVMax() - sp.getVMin();
        final float[] shade = {0.5F, 1.0F, 0.8F, 0.8F, 0.6F, 0.6F};
        final float[] out = new float[MAT_TEXELS * 4];
        for (int f = 0; f < 6; f++) {
            final float[] a =
                    f <= 1
                            ? new float[] {u0, v0, du, 0.0F, 0.0F, dv, shade[f]}
                            : new float[] {u0, v0 + dv, du, 0.0F, 0.0F, -dv, shade[f]};
            put(out, f, 0, a, LF_ON | (water ? LF_TINT : 0));
        }
        final int mf = MF_CULL_SAME | MF_LIQUID | (water ? MF_TRANSLUCENT : 0);
        return commit(
                out, KIND_LIQUID, 0, 0, 0, 1, h, 1, water ? TINT_WATER : TINT_NONE, 0xFFFFFF, mf);
    }

    private static float[] affine(int[] v, int ca, int cb) {
        final int stride = v.length / 4;
        final float[] A = new float[4], B = new float[4], U = new float[4], V = new float[4];
        for (int k = 0; k < 4; k++) {
            final int o = k * stride;
            A[k] = Float.intBitsToFloat(v[o + ca]);
            B[k] = Float.intBitsToFloat(v[o + cb]);
            U[k] = Float.intBitsToFloat(v[o + 4]);
            V[k] = Float.intBitsToFloat(v[o + 5]);
        }
        final int[][] tri = {{0, 1, 2}, {0, 1, 3}, {0, 2, 3}, {1, 2, 3}};
        for (int[] t : tri) {
            final float a1 = A[t[1]] - A[t[0]],
                    b1 = B[t[1]] - B[t[0]],
                    a2 = A[t[2]] - A[t[0]],
                    b2 = B[t[2]] - B[t[0]];
            final float det = a1 * b2 - a2 * b1;
            if (Math.abs(det) < 1.0e-5F) {
                continue;
            }
            final float du1 = U[t[1]] - U[t[0]],
                    du2 = U[t[2]] - U[t[0]],
                    dv1 = V[t[1]] - V[t[0]],
                    dv2 = V[t[2]] - V[t[0]];
            final float uau = (du1 * b2 - du2 * b1) / det, ubu = (a1 * du2 - a2 * du1) / det;
            final float uav = (dv1 * b2 - dv2 * b1) / det, ubv = (a1 * dv2 - a2 * dv1) / det;
            final float u0 = U[t[0]] - uau * A[t[0]] - ubu * B[t[0]],
                    v0 = V[t[0]] - uav * A[t[0]] - ubv * B[t[0]];
            return new float[] {u0, v0, uau, uav, ubu, ubv, (v[3] & 255) / 255.0F};
        }
        return null;
    }

    static void reset() {
        jobWorld = null;
    }
}
