package dev.apex.misc;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;

public final class LightEngine {
    private static final long B = 1L << 25, M26 = (1L << 26) - 1;
    private static final int[] DX = {-1, 1, 0, 0, 0, 0},
            DY = {0, 0, -1, 1, 0, 0},
            DZ = {0, 0, 0, 0, -1, 1};
    private static volatile byte[] OP, LUM;

    private static void tables() {
        final byte[] op = new byte[4096], lum = new byte[4096];
        for (int i = 0; i < 4096; i++) {
            Block b;
            try {
                b = Block.byId(i);
            } catch (RuntimeException e) {
                b = null;
            }
            if (b == null) {
                op[i] = 1;
                continue;
            }
            int o = b.getOpacity();
            if (o >= 15 && b.getLightLevel() > 0) {
                o = 1;
            }
            op[i] = (byte) Math.max(o, 1);
            lum[i] = (byte) b.getLightLevel();
        }
        LUM = lum;
        OP = op;
    }

    private static final class Ctx {
        WorldChunk c;
        long key;
        final char[][] st = new char[16][];
        final byte[][] sky = new byte[16][], blk = new byte[16][];
        final int[] hm = new int[256];
        boolean marked;
    }

    private final Ctx[] pool = new Ctx[64];
    private final long[] ckey = new long[64];
    private int cookie = 1;
    private final int[] ckick = new int[64];

    private long[] pend = new long[256], dec = new long[1024];
    private final long[][] ib = new long[16][];
    private final int[] ibn = new int[16];
    private int top;
    private int np, ni, nd;
    private long[] dsec = new long[256];
    private int ndsec;
    private final LongOpenHashSet seenSec = new LongOpenHashSet();
    private final Orig orig = new Orig();
    private int diffAt;
    private boolean diffing;

    private static final class Orig {
        long[] k = new long[4096];
        byte[] v = new byte[4096];
        int[] used = new int[2048];
        int n;

        Orig() {
            Arrays.fill(k, -1L);
        }

        void putIfAbsent(long key, byte val) {
            if ((n + 1) * 2 > k.length) {
                grow();
            }
            final int m = k.length - 1;
            int i = (int) (key ^ key >>> 21 ^ key >>> 42) * 0x9E3779B9 & m;
            while (k[i] != -1L) {
                if (k[i] == key) {
                    return;
                }
                i = i + 1 & m;
            }
            k[i] = key;
            v[i] = val;
            if (n == used.length) {
                used = Arrays.copyOf(used, n * 2);
            }
            used[n++] = i;
        }

        private void grow() {
            final long[] ok = k;
            final byte[] ov = v;
            final int[] ou = used;
            final int on = n;
            k = new long[ok.length * 2];
            v = new byte[ok.length * 2];
            used = new int[ou.length * 2];
            Arrays.fill(k, -1L);
            n = 0;
            for (int j = 0; j < on; j++) {
                putIfAbsent(ok[ou[j]], ov[ou[j]]);
            }
        }

        void clear() {
            if (k.length > 1 << 20) {
                k = new long[4096];
                v = new byte[4096];
                used = new int[2048];
                Arrays.fill(k, -1L);
            } else {
                for (int j = 0; j < n; j++) {
                    k[used[j]] = -1L;
                }
            }
            n = 0;
        }
    }

    private final LongOpenHashSet queuedSet = new LongOpenHashSet();
    private final BlockPos.Mutable sp = new BlockPos.Mutable();
    public static boolean notifyingNow;
    private final BlockPos.Mutable mp = new BlockPos.Mutable();
    private World w;
    private boolean sky, dark;
    private byte[] op, lum;
    private Ctx last;
    private int lastCx = Integer.MIN_VALUE, lastCz;

    private static long pack(int x, int y, int z, int level) {
        return (x + B) | (z + B) << 26 | (long) y << 52 | (long) level << 60;
    }

    private static int X(long v) {
        return (int) (v & M26) - (int) B;
    }

    private static int Z(long v) {
        return (int) (v >> 26 & M26) - (int) B;
    }

    private static int Y(long v) {
        return (int) (v >> 52 & 255);
    }

    private static int L(long v) {
        return (int) (v >>> 60);
    }

    private static final long BUDGET_NANOS = 2_500_000L;
    private long[] later = new long[64];
    private int nlater;
    private boolean active, groupOpen, notifying;
    private int gi, gj, stage, idx, ticksActive, steps, nk;
    private long deadline;

    private boolean outOfTime() {
        return (++steps & 63) == 0 && System.nanoTime() > deadline;
    }

    public boolean queue(World world, LightType lt, BlockPos p) {
        if (!world.isAreaLoaded(p, 1, false)) {
            return false;
        }
        if (!active && settled(world, lt, p)) {
            return true;
        }
        final long v = pack(p.getX(), p.getY(), p.getZ(), lt == LightType.SKY ? 1 : 0);
        if (!queuedSet.add(v)) {
            return true;
        }
        if (owner == null || owner.get() != world) {
            owner = new java.lang.ref.WeakReference<>(world);
        }
        live = this;
        if (active) {
            if (nlater == later.length) {
                later = Arrays.copyOf(later, nlater * 2);
            }
            later[nlater++] = v;
            return true;
        }
        if (np == pend.length) {
            pend = Arrays.copyOf(pend, np * 2);
        }
        pend[np++] = v;
        return true;
    }

    private final BlockPos.Mutable nq = new BlockPos.Mutable();

    private boolean settled(World world, LightType lt, BlockPos p) {
        final boolean skyType = lt == LightType.SKY;
        final int stored = world.getLight(lt, p);
        final int want;
        if (skyType && world.hasSkyAccess(p)) {
            want = 15;
        } else {
            final Block b = world.getBlockState(p).getBlock();
            final int glow = b.getLightLevel();
            int op = b.getOpacity();
            if (op >= 15 && glow > 0) {
                op = 1;
            }
            op = Math.max(op, 1);
            if (op >= 15) {
                want = 0;
            } else {
                int best = skyType ? 0 : glow;
                for (int d = 0; d < 6 && best < 14; d++) {
                    nq.set(p.getX() + DX[d], p.getY() + DY[d], p.getZ() + DZ[d]);
                    best = Math.max(best, world.getLight(lt, nq) - op);
                }
                want = best;
            }
        }
        return stored == want;
    }

    private static volatile LightEngine live;
    private long lastSlice, lastSliceClock, activeSince;
    private java.lang.ref.WeakReference<World> owner;

    public void flush(World world) {
        if (np == 0 && !active || job == 1) {
            return;
        }
        if (System.nanoTime() - lastSlice < 150_000_000L) {
            return;
        }
        run(world, 0L);
    }

    public static void frameSlice() {
        final LightEngine e = live;
        if (e == null || (e.np == 0 && !e.active)) {
            return;
        }
        final World wd = e.owner == null ? null : e.owner.get();
        if (wd == null) {
            live = null;
            return;
        }
        final long now = System.nanoTime();
        final long since =
                e.lastSliceClock == 0L ? 1_000_000L : Math.min(now - e.lastSliceClock, 50_000_000L);
        e.lastSliceClock = now;
        e.lastSlice = now;
        final long age = e.active ? now - e.activeSince : 0L;
        final double share = age > 8_000_000_000L ? 0.05 : age > 2_000_000_000L ? 0.04 : 0.03;
        final long budget =
                Cadence.allowance(
                        60_000L,
                        Math.max(
                                60_000L,
                                Math.min(800_000L, (long) (since * share * Cadence.scale()))));
        final long t0 = System.nanoTime();
        e.run(wd, budget);
        Cadence.spent(System.nanoTime() - t0);
    }

    private void run(World world, long frameBudget) {
        if (np == 0 && !active) {
            return;
        }
        solveSlice(world, frameBudget);
    }

    private void solveSlice(World world, long frameBudget) {
        if (job == 1) {
            return;
        }
        if (job == 2) {
            job = 0;
            snap = null;
        }
        if (OP == null) {
            tables();
        }
        this.op = OP;
        this.lum = LUM;
        this.w = world;
        this.dark = world.dimension.isDark();
        cookie++;
        last = null;
        lastCx = Integer.MIN_VALUE;
        if (!active) {
            partition();
            queuedSet.clear();
            gi = 0;
            groupOpen = false;
            active = true;
            ticksActive = 0;
            activeSince = System.nanoTime();
        }
        ticksActive++;
        deadline =
                System.nanoTime()
                        + (frameBudget > 0L
                                ? frameBudget
                                : ticksActive > 400
                                        ? 6_000_000L
                                        : ticksActive > 40 ? 4_000_000L : BUDGET_NANOS);
        steps = 0;
        if (frameBudget > 0L && gi < np && snapshot(world)) {
            job = 1;
            LW.execute(
                    () -> {
                        try {
                            deadline = Long.MAX_VALUE;
                            steps = 0;
                            solveLoop();
                        } catch (Throwable t) {
                            dev.apex.Apex.LOG.warn(
                                    "light engine: the worker failed ({})", t.toString());
                            gi = np;
                        } finally {
                            job = 2;
                        }
                    });
            this.w = null;
            return;
        }
        if (!solveLoop()) {
            this.w = null;
            return;
        }
        np = 0;
        if (!notifying) {
            if (!diffing) {
                diffing = true;
                diffAt = 0;
            }
            if (!diffMarks()) {
                this.w = null;
                return;
            }
            diffing = false;
            orig.clear();
            nk = 0;
            notifying = true;
        }
        if (!notifyDirty(world)) {
            this.w = null;
            return;
        }
        notifying = false;
        active = false;
        if (nlater > 0) {
            if (later.length > pend.length) {
                pend = new long[later.length];
            }
            int n = 0;
            for (int i = 0; i < nlater; i++) {
                final long v = later[i];
                sp.set(X(v), Y(v), Z(v));
                if (settled(world, L(v) == 1 ? LightType.SKY : LightType.BLOCK, sp)) {
                    queuedSet.remove(v);
                    continue;
                }
                pend[n++] = v;
            }
            np = n;
            nlater = 0;
        }
        this.w = null;
    }

    private boolean solveLoop() {
        while (gi < np) {
            final int t = L(pend[gi]);
            if (!groupOpen) {
                int j = gi;
                while (j < np && L(pend[j]) == t) {
                    j++;
                }
                gj = j;
                if (t == 1 && dark) {
                    gi = gj;
                    continue;
                }
                stage = 0;
                idx = gi;
                ni = nd = 0;
                Arrays.fill(ibn, 0);
                top = 0;
                groupOpen = true;
            }
            this.sky = t == 1;
            if (!solve(gi, gj)) {
                return false;
            }
            groupOpen = false;
            gi = gj;
        }
        return true;
    }

    private static final java.util.concurrent.ExecutorService LW =
            java.util.concurrent.Executors.newSingleThreadExecutor(
                    r -> {
                        final Thread t = new Thread(r, "Nyxel-Light");
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    });
    private volatile int job;
    private WorldChunk[] snap;
    private int snX, snZ, snW;

    private boolean snapshot(World world) {
        int x0 = Integer.MAX_VALUE,
                x1 = Integer.MIN_VALUE,
                z0 = Integer.MAX_VALUE,
                z1 = Integer.MIN_VALUE;
        for (int i = gi; i < np; i++) {
            final long v = pend[i];
            final int cx = X(v) >> 4, cz = Z(v) >> 4;
            x0 = Math.min(x0, cx);
            x1 = Math.max(x1, cx);
            z0 = Math.min(z0, cz);
            z1 = Math.max(z1, cz);
        }
        x0 -= 2;
        z0 -= 2;
        x1 += 2;
        z1 += 2;
        final int w = x1 - x0 + 1, h = z1 - z0 + 1;
        if (w * h > 4096) {
            return false;
        }
        final WorldChunk[] g = new WorldChunk[w * h];
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                mp.set(cx * 16, 0, cz * 16);
                g[(cz - z0) * w + cx - x0] =
                        world.isChunkLoaded(mp) ? world.getChunkAt(cx, cz) : null;
            }
        }
        snX = x0;
        snZ = z0;
        snW = w;
        snap = g;
        return true;
    }

    private void partition() {
        int i = 0, j = np - 1;
        while (i <= j) {
            if (L(pend[i]) == 0) {
                i++;
            } else if (L(pend[j]) != 0) {
                j--;
            } else {
                final long t = pend[i];
                pend[i] = pend[j];
                pend[j] = t;
                i++;
                j--;
            }
        }
    }

    private boolean diffMarks() {
        final boolean sky0 = sky;
        int n = 0;
        try {
            final long[] ks = orig.k;
            while (diffAt < orig.n) {
                final int at = orig.used[diffAt++];
                final long key = ks[at];
                sky = L(key) == 1;
                final int x = X(key), y = Y(key), z = Z(key);
                if (get(x, y, z) != orig.v[at]) {
                    mark(x, y, z);
                }
                if ((++n & 255) == 0 && System.nanoTime() > deadline) {
                    return false;
                }
            }
            return true;
        } finally {
            sky = sky0;
        }
    }

    private boolean notifyDirty(World world) {
        int n = 0;
        while (nk < ndsec) {
            final long s = dsec[nk++];
            final int sx = (int) (s >> 38), sz = (int) (s << 26 >> 38), sy = (int) (s & 0xFFF);
            notifyingNow = true;
            try {
                world.notifyLightChanged(mp.set(sx * 16 + 8, sy * 16 + 8, sz * 16 + 8));
            } finally {
                notifyingNow = false;
            }
            if ((++n & 15) == 0 && System.nanoTime() > deadline) {
                return false;
            }
        }
        ndsec = 0;
        nk = 0;
        lastMark = Long.MIN_VALUE;
        seenSec.clear();
        return true;
    }

    private void markSection(int sx, int sy, int sz) {
        if (sy < 0 || sy > 15) {
            return;
        }
        final long k = ((long) sx & 0x3FFFFFFL) << 38 | ((long) sz & 0x3FFFFFFL) << 12 | sy;
        if (seenSec.add(k)) {
            if (ndsec == dsec.length) {
                dsec = Arrays.copyOf(dsec, ndsec * 2);
            }
            dsec[ndsec++] = k;
        }
    }

    private long lastMark = Long.MIN_VALUE;

    private void mark(int x, int y, int z) {
        final int sx = x >> 4, sy = y >> 4, sz = z >> 4;
        final int lx = x & 15, ly = y & 15, lz = z & 15;
        if (lx != 0 && lx != 15 && ly != 0 && ly != 15 && lz != 0 && lz != 15) {
            final long key = ((long) sx & 0x3FFFFFFL) << 38 | ((long) sz & 0x3FFFFFFL) << 12 | sy;
            if (key == lastMark) {
                return;
            }
            lastMark = key;
            markSection(sx, sy, sz);
            return;
        }
        final int x0 = lx == 0 ? -1 : 0, x1 = lx == 15 ? 1 : 0;
        final int y0 = ly == 0 ? -1 : 0, y1 = ly == 15 ? 1 : 0;
        final int z0 = lz == 0 ? -1 : 0, z1 = lz == 15 ? 1 : 0;
        for (int a = x0; a <= x1; a++) {
            for (int b = y0; b <= y1; b++) {
                for (int c = z0; c <= z1; c++) {
                    markSection(sx + a, sy + b, sz + c);
                }
            }
        }
    }

    private Ctx ctx(int x, int z) {
        final int cx = x >> 4, cz = z >> 4;
        if (cx == lastCx && cz == lastCz) {
            return last;
        }
        final long key = (cx & 0xFFFFFFFFL) << 32 | (cz & 0xFFFFFFFFL);
        final int s = (int) ((key ^ key >>> 29 ^ key >>> 7) & 63);
        Ctx k = pool[s];
        if (k != null && ckey[s] == key && ckick[s] == cookie) {
            lastCx = cx;
            lastCz = cz;
            last = k.c == null ? null : k;
            return last;
        }
        if (k == null) {
            k = pool[s] = new Ctx();
        }
        ckey[s] = key;
        ckick[s] = cookie;
        k.marked = false;
        final WorldChunk[] sn = snap;
        final WorldChunk c;
        if (sn != null) {
            final int ox = cx - snX, oz = cz - snZ;
            c =
                    ox < 0 || oz < 0 || ox >= snW || oz * snW + ox >= sn.length
                            ? null
                            : sn[oz * snW + ox];
        } else {
            mp.set(x, 0, z);
            c = w.isChunkLoaded(mp) ? w.getChunkAt(cx, cz) : null;
        }
        k.c = c;
        if (c != null) {
            final WorldChunkSection[] secs = c.getSections();
            for (int i = 0; i < 16; i++) {
                final WorldChunkSection sec = secs[i];
                if (sec == null) {
                    k.st[i] = null;
                    k.sky[i] = null;
                    k.blk[i] = null;
                } else {
                    k.st[i] = sec.getBlockStates();
                    k.blk[i] = sec.getBlockLightStorage().getData();
                    k.sky[i] =
                            dark || sec.getSkyLightStorage() == null
                                    ? null
                                    : sec.getSkyLightStorage().getData();
                }
            }
            for (int i = 0; i < 256; i++) {
                k.hm[i] = c.getHeight(i & 15, i >> 4);
            }
        }
        lastCx = cx;
        lastCz = cz;
        last = c == null ? null : k;
        return last;
    }

    private static int nib(byte[] d, int i) {
        final int v = d[i >> 1];
        return (i & 1) == 0 ? v & 15 : v >> 4 & 15;
    }

    private static void setNib(byte[] d, int i, int v) {
        final int j = i >> 1, o = d[j];
        d[j] = (byte) ((i & 1) == 0 ? o & 0xF0 | v : o & 0x0F | v << 4);
    }

    private static int idx(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    private int get(int x, int y, int z) {
        if (y < 0 || y > 255) {
            return -1;
        }
        final Ctx k = ctx(x, z);
        if (k == null) {
            return -1;
        }
        if (sky) {
            if (dark) {
                return 0;
            }
            final byte[] d = k.sky[y >> 4];
            if (d == null) {
                return k.hm[(z & 15) << 4 | (x & 15)] <= y ? 15 : 0;
            }
            return nib(d, idx(x, y, z));
        }
        final byte[] d = k.blk[y >> 4];
        return d == null ? 0 : nib(d, idx(x, y, z));
    }

    private void set(Ctx k, int x, int y, int z, int v) {
        final int sec = y >> 4;
        byte[] d = sky ? k.sky[sec] : k.blk[sec];
        final int was =
                d != null
                        ? nib(d, idx(x, y, z))
                        : sky ? (k.hm[(z & 15) << 4 | (x & 15)] <= y ? 15 : 0) : 0;
        orig.putIfAbsent(pack(x, y, z, sky ? 1 : 0), (byte) was);
        if (d == null) {
            k.c.setLight(sky ? LightType.SKY : LightType.BLOCK, mp.set(x, y, z), v);
            final WorldChunkSection[] arr = k.c.getSections();
            WorldChunkSection s = arr[sec];
            if (s == null) {
                s = arr[sec] = new WorldChunkSection(sec << 4, !dark);
                if (sky) {
                    if (!dark) {
                        s.setSkyLight(x & 15, y & 15, z & 15, v);
                    }
                } else {
                    s.setBlockLight(x & 15, y & 15, z & 15, v);
                }
                k.c.setDirty(true);
            }
            k.st[sec] = s.getBlockStates();
            k.blk[sec] = s.getBlockLightStorage().getData();
            k.sky[sec] =
                    dark || s.getSkyLightStorage() == null
                            ? null
                            : s.getSkyLightStorage().getData();
        } else {
            setNib(d, idx(x, y, z), v);
            if (!k.marked) {
                k.marked = true;
                k.c.setDirty(true);
            }
        }
    }

    private void set(int x, int y, int z, int v) {
        final Ctx k = ctx(x, z);
        if (k != null) {
            set(k, x, y, z, v);
        }
    }

    private int opacityAt(Ctx k, int x, int y, int z) {
        final char[] s = k.st[y >> 4];
        return s == null ? 1 : op[s[idx(x, y, z)] >> 4];
    }

    private int source(Ctx k, int x, int y, int z) {
        if (sky) {
            return y >= k.hm[(z & 15) << 4 | (x & 15)] ? 15 : 0;
        }
        final char[] s = k.st[y >> 4];
        return s == null ? 0 : lum[s[idx(x, y, z)] >> 4];
    }

    private int raw(int x, int y, int z) {
        final Ctx k = ctx(x, z);
        if (k == null || y < 0 || y > 255) {
            return 0;
        }
        final int own = source(k, x, y, z);
        final int o = opacityAt(k, x, y, z);
        if (own >= 15 || o >= 15) {
            return o >= 15 ? 0 : own;
        }
        int best = own;
        for (int d = 0; d < 6; d++) {
            final int n = get(x + DX[d], y + DY[d], z + DZ[d]) - o;
            if (n > best) {
                best = n;
            }
        }
        return best;
    }

    private boolean solve(int from, int to) {
        if (stage == 0) {
            while (idx < to) {
                final long v = pend[idx++];
                final int x = X(v), y = Y(v), z = Z(v), cur = get(x, y, z);
                if (cur > 0 && raw(x, y, z) < cur) {
                    clear(x, y, z, cur);
                }
                if (outOfTime()) {
                    return false;
                }
            }
            stage = 1;
        }
        if (stage == 1) {
            if (!drain()) {
                return false;
            }
            stage = 2;
            idx = from;
        }
        if (stage == 2) {
            while (idx < to) {
                final long v = pend[idx++];
                final int x = X(v), y = Y(v), z = Z(v), r = raw(x, y, z);
                if (r > get(x, y, z)) {
                    set(x, y, z, r);
                    push(x, y, z, r);
                }
                if (outOfTime()) {
                    return false;
                }
            }
            stage = 3;
        }
        return spread();
    }

    private void clear(int x, int y, int z, int old) {
        final Ctx k = ctx(x, z);
        set(k, x, y, z, 0);
        if (nd == dec.length) {
            dec = Arrays.copyOf(dec, nd * 2);
        }
        dec[nd++] = pack(x, y, z, old);
        final int own = source(k, x, y, z);
        if (own > 0) {
            set(k, x, y, z, own);
            push(x, y, z, own);
        }
    }

    private boolean drain() {
        while (nd > 0) {
            if (outOfTime()) {
                return false;
            }
            final long v = dec[--nd];
            final int x = X(v), y = Y(v), z = Z(v), lvl = L(v);
            for (int d = 0; d < 6; d++) {
                final int a = x + DX[d], b = y + DY[d], c = z + DZ[d];
                final int nl = get(a, b, c);
                if (nl <= 0) {
                    continue;
                }
                if (nl < lvl && !(b >= 0 && b <= 255 && ownLight(a, b, c) >= nl)) {
                    clear(a, b, c, nl);
                } else {
                    push(a, b, c, nl);
                }
            }
        }
        return true;
    }

    private int ownLight(int x, int y, int z) {
        final Ctx k = ctx(x, z);
        return k == null ? 0 : source(k, x, y, z);
    }

    private boolean spread() {
        while (ni > 0) {
            if (outOfTime()) {
                return false;
            }
            while (ibn[top] == 0) {
                top--;
            }
            final long v = ib[top][--ibn[top]];
            ni--;
            final int x = X(v), y = Y(v), z = Z(v), lvl = L(v);
            if (get(x, y, z) != lvl) {
                continue;
            }
            if (lvl <= 1 && !sky) {
                continue;
            }
            relax(x - 1, y, z, lvl);
            relax(x + 1, y, z, lvl);
            relax(x, y - 1, z, lvl);
            relax(x, y + 1, z, lvl);
            relax(x, y, z - 1, lvl);
            relax(x, y, z + 1, lvl);
        }
        return true;
    }

    private void relax(int a, int b, int c, int lvl) {
        if (b < 0 || b > 255) {
            return;
        }
        final Ctx k = ctx(a, c);
        if (k == null) {
            return;
        }
        final int sec = b >> 4, i = idx(a, b, c), col = (c & 15) << 4 | (a & 15);
        final int cand;
        final boolean open = sky && b >= k.hm[col];
        if (open) {
            cand = 15;
        } else {
            final char[] s = k.st[sec];
            final int o = s == null ? 1 : op[s[i] >> 4];
            cand = o >= 15 ? 0 : lvl - o;
        }
        if (cand <= 0) {
            return;
        }
        final byte[] d = sky ? k.sky[sec] : k.blk[sec];
        final int cur = d != null ? nib(d, i) : sky ? (k.hm[col] <= b ? 15 : 0) : 0;
        if (cand > cur) {
            set(k, a, b, c, cand);
            push(a, b, c, cand);
        }
    }

    private void push(int x, int y, int z, int lvl) {
        final int l = lvl & 15;
        long[] a = ib[l];
        if (a == null) {
            a = ib[l] = new long[256];
        } else if (ibn[l] == a.length) {
            a = ib[l] = Arrays.copyOf(a, ibn[l] * 2);
        }
        a[ibn[l]++] = pack(x, y, z, lvl);
        ni++;
        if (l > top) {
            top = l;
        }
    }
}
