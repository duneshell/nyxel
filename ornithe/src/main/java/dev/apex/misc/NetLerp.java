package dev.apex.misc;

import dev.apex.ApexConfig;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;

public final class NetLerp {
    private NetLerp() {}

    static final long TICK = 50_000_000L;
    private static final int N = 16, M = N - 1;
    private static final double SNAP = 16.0, DECAY = 18.0;

    private static final class S {
        final long[] t = new long[N], ht = new long[N];
        final double[] x = new double[N],
                y = new double[N],
                z = new double[N],
                yaw = new double[N],
                pitch = new double[N],
                hy = new double[N];
        int n, hn;
        long arrived = -1L, last;
        double lat, jit = 5.0e6, gaps = 2.0, d = 0.12e9;
        double ox, oy, oz, oyaw, opitch, ohy;
        long oAt;
    }

    public static double gMean = 0.1, gJit = 0.005, gErr, rate;
    public static double delay = 0.12;
    private static int corrections;
    private static long rateAt;

    private static final Int2ObjectOpenHashMap<S> MAP = new Int2ObjectOpenHashMap<>();
    private static Object world;
    private static int sweep;
    private static long tickBase, frameNow;
    private static int tickN, tickI;
    public static long pending;
    public static boolean pendingGround;
    private static final double[] OUT = new double[6], TMP = new double[6];

    public static boolean on() {
        return ApexConfig.netLerp;
    }

    public static float pt;

    public static void frame(int ticks, float pt) {
        NetLerp.pt = pt;
        frameNow = System.nanoTime();
        FrameStats.frame(frameNow);
        tickBase = frameNow - (long) ((pt + ticks) * TICK);
        tickN = ticks;
        tickI = 0;
    }

    public static long now() {
        return frameNow != 0L ? frameNow : System.nanoTime();
    }

    public static void onTick() {
        tickI++;
        if (++sweep >= 600) {
            sweep = 0;
            final Minecraft mc = Minecraft.getInstance();
            if (mc.world == null) {
                MAP.clear();
            } else {
                MAP.keySet().removeIf(id -> mc.world.getEntity(id) == null);
            }
        }
    }

    private static long tickTime() {
        return tickI >= 1 && tickI <= tickN ? tickBase + tickI * TICK : System.nanoTime();
    }

    private static boolean ours(Entity e) {
        final Minecraft mc = Minecraft.getInstance();
        return on()
                && e.world != null
                && e.world.isClient
                && e != mc.player
                && e.vehicle == null
                && e.rider == null;
    }

    private static long tickNs() {
        return (long) (NetClock.tickLen * 1.0e9);
    }

    private static long timeline(S s, long arr, boolean move) {
        final long tk = tickNs();
        if (s.arrived < 0L) {
            s.arrived = arr;
            s.lat = 0.0;
            s.last = arr;
            return arr;
        }
        final double g = (arr - s.arrived) / (double) tk;
        if (move) {
            s.arrived = arr;
            if (g > 0.5 && g < 4.5) {
                s.gaps += (Math.rint(g) - s.gaps) * 0.1;
            }
        }
        final long f = Math.max(1L, Math.round(s.gaps)) * tk;
        final double ahead = arr - s.lat - s.last;
        final double x = ahead / tk, fr = f / (double) tk, k = Math.rint(x / fr) * fr;
        final long n =
                (move && k >= 1.0 && Math.abs(x - k) < 0.7
                                ? Math.round(k)
                                : Math.max(move ? 1L : 0L, Math.round(x)))
                        * tk;
        final long t = s.last + n;
        final double e = arr - t;
        s.lat += e > s.lat ? 1.0e7 : -1.0e7;
        s.jit += (Math.abs(e - s.lat) - s.jit) * 0.05;
        if (move) {
            s.last = t;
        }
        s.d = s.lat + Math.min(0.3e9, f + 3.0 * s.jit + 4.0e6);
        delay += (s.d / 1.0e9 - delay) * 0.05;
        gMean += (f / 1.0e9 - gMean) * 0.05;
        gJit += (s.jit / 1.0e9 - gJit) * 0.05;
        return t;
    }

    private static void at(S s, long rt, double[] out) {
        final int lo = Math.max(0, s.n - N);
        int i = s.n - 1;
        while (i > lo && s.t[i & M] > rt) {
            i--;
        }
        final int a = i & M, b = (i + 1) & M;
        if (i == s.n - 1 || s.t[a] >= rt) {
            set(s, a, a, 0.0, out);
            return;
        }
        set(s, a, b, (rt - s.t[a]) / (double) (s.t[b] - s.t[a]), out);
    }

    private static void set(S s, int a, int b, double f, double[] out) {
        out[0] = s.x[a] + (s.x[b] - s.x[a]) * f;
        out[1] = s.y[a] + (s.y[b] - s.y[a]) * f;
        out[2] = s.z[a] + (s.z[b] - s.z[a]) * f;
        out[3] = s.yaw[a] + wrap(s.yaw[b] - s.yaw[a]) * f;
        out[4] = s.pitch[a] + (s.pitch[b] - s.pitch[a]) * f;
    }

    private static double headAt(S s, long rt) {
        final int lo = Math.max(0, s.hn - N);
        int i = s.hn - 1;
        while (i > lo && s.ht[i & M] > rt) {
            i--;
        }
        final int a = i & M, b = (i + 1) & M;
        if (i == s.hn - 1 || s.ht[a] >= rt) {
            return s.hy[a];
        }
        return s.hy[a] + wrap(s.hy[b] - s.hy[a]) * (rt - s.ht[a]) / (double) (s.ht[b] - s.ht[a]);
    }

    private static final double[] BOX = new double[5];

    private static void show(S s, long t, double[] out) {
        final long rt = t - (long) s.d;
        double x = 0.0, y = 0.0, z = 0.0, yaw = 0.0, p = 0.0;
        for (int i = 0; i < 5; i++) {
            at(s, rt + (i - 2) * 25_000_000L, BOX);
            x += BOX[0];
            y += BOX[1];
            z += BOX[2];
            yaw += BOX[3];
            p += BOX[4];
        }
        out[3] = yaw / 5.0;
        out[0] = x / 5.0;
        out[1] = y / 5.0;
        out[2] = z / 5.0;
        out[4] = p / 5.0;
        final double e = Math.exp(-DECAY * Math.max(0.0, (t - s.oAt) / 1.0e9));
        out[0] += s.ox * e;
        out[1] += s.oy * e;
        out[2] += s.oz * e;
        out[3] += s.oyaw * e;
        out[4] += s.opitch * e;
        out[5] = s.hn == 0 ? 0.0 : headAt(s, t - (long) s.d) + s.ohy * e;
    }

    private static S make(Entity e) {
        if (e.world != world) {
            world = e.world;
            MAP.clear();
        }
        S s = MAP.get(e.getNetworkId());
        if (s == null) {
            s = new S();
            MAP.put(e.getNetworkId(), s);
        }
        return s;
    }

    private static void pre(S s, long now) {
        if (s.n > 0) {
            show(s, now, TMP);
        }
    }

    private static void post(S s, long now) {
        if (s.n == 0) {
            return;
        }
        s.ox = s.oy = s.oz = s.oyaw = s.opitch = s.ohy = 0.0;
        s.oAt = now;
        show(s, now, OUT);
        s.ox = TMP[0] - OUT[0];
        s.oy = TMP[1] - OUT[1];
        s.oz = TMP[2] - OUT[2];
        s.oyaw = wrap(TMP[3] - OUT[3]);
        s.opitch = TMP[4] - OUT[4];
        s.ohy = wrap(TMP[5] - OUT[5]);
        final double err = s.ox * s.ox + s.oy * s.oy + s.oz * s.oz;
        if (err > SNAP) {
            s.ox = s.oy = s.oz = 0.0;
        } else if (err > 1.0e-6) {
            gErr += (Math.sqrt(err) - gErr) * 0.02;
            corrections++;
        }
        if (now - rateAt > 1_000_000_000L) {
            rate = corrections * 1.0e9 / Math.max(1L, now - rateAt);
            corrections = 0;
            rateAt = now;
        }
    }

    public static boolean pendingHead;
    public static long pendingHeadAt;

    public static void head(LivingEntity e, float yaw) {
        long at = pendingHeadAt;
        final boolean packet = pendingHead;
        pendingHead = false;
        pendingHeadAt = 0L;
        if (!packet || e.world == null || !e.world.isClient || !ours(e)) {
            return;
        }
        if (at == 0L) {
            at = System.nanoTime();
        }
        final S s = make(e);
        final long now = now();
        if (s.n == 0) {
            return;
        }
        pre(s, now);
        at = timeline(s, at, false);
        if (s.hn > 0) {
            final int l = (s.hn - 1) & M;
            if (at <= s.ht[l]) {
                at = s.ht[l] + 1L;
            }
            final long step = Math.max(1L, Math.round(s.gaps)) * tickNs();
            if (at - s.ht[l] > step * 5 / 2) {
                push(s.ht, s.hy, s.hn++, at - step, s.hy[l]);
            }
            yaw = (float) (s.hy[(s.hn - 1) & M] + wrap(yaw - s.hy[(s.hn - 1) & M]));
        } else {
            push(s.ht, s.hy, s.hn++, at - (long) s.d - TICK, yaw);
        }
        push(s.ht, s.hy, s.hn++, at, yaw);
        post(s, now);
    }

    private static void push(long[] t, double[] v, int i, long at, double val) {
        t[i & M] = at;
        v[i & M] = val;
    }

    public static float headYaw(LivingEntity e, float vanilla) {
        if (!on() || frameNow == 0L) {
            return vanilla;
        }
        final S s = MAP.get(e.getNetworkId());
        if (s == null || s.hn == 0 || s.n == 0 || e.vehicle != null) {
            return vanilla;
        }
        show(s, frameNow, OUT);
        return vanilla + (float) wrap(OUT[5] - vanilla);
    }

    public static boolean receive(Entity e, double x, double y, double z, float yaw, float pitch) {
        long at = pending;
        pending = 0L;
        pendingGround = false;
        if (e.world == null || !e.world.isClient) {
            return false;
        }
        if (!ours(e)) {
            MAP.remove(e.getNetworkId());
            return false;
        }
        if (at == 0L) {
            at = System.nanoTime();
        }
        final S s = make(e);
        final long now = now();
        if (s.n > 0) {
            final int l = (s.n - 1) & M;
            final double dx = x - s.x[l], dy = y - s.y[l], dz = z - s.z[l];
            if (dx * dx + dy * dy + dz * dz > SNAP) {
                s.n = 0;
                s.hn = 0;
                s.arrived = -1L;
                s.ox = s.oy = s.oz = s.oyaw = s.opitch = s.ohy = 0.0;
            }
        }
        if (s.n == 0) {
            at = timeline(s, at, true);
            add(s, at - (long) s.d - TICK, x, y, z, yaw, pitch);
            add(s, at, x, y, z, yaw, pitch);
            return true;
        }
        pre(s, now);
        final int l = (s.n - 1) & M;
        final long prev = s.t[l];
        at = timeline(s, at, true);
        final long step = Math.max(1L, Math.round(s.gaps)) * tickNs();
        if (at - prev > step * 5 / 2) {
            add(s, at - step, s.x[l], s.y[l], s.z[l], (float) s.yaw[l], (float) s.pitch[l]);
        }
        add(s, at, x, y, z, (float) (s.yaw[l] + wrap(yaw - s.yaw[l])), pitch);
        post(s, now);
        return true;
    }

    private static void add(S s, long at, double x, double y, double z, float yaw, float pitch) {
        final int i = s.n++ & M;
        s.t[i] = at;
        s.x[i] = x;
        s.y[i] = y;
        s.z[i] = z;
        s.yaw[i] = yaw;
        s.pitch[i] = pitch;
    }

    private static double wrap(double d) {
        d %= 360.0;
        if (d >= 180.0) {
            d -= 360.0;
        } else if (d < -180.0) {
            d += 360.0;
        }
        return d;
    }

    public static void tick(Entity e) {
        if (e.world == null || !e.world.isClient || MAP.isEmpty()) {
            return;
        }
        final S s = MAP.get(e.getNetworkId());
        if (s == null || s.n == 0) {
            return;
        }
        if (!ours(e)) {
            MAP.remove(e.getNetworkId());
            return;
        }
        place(e, s, tickTime() + TICK);
    }

    public static void tickEnd(Entity e) {
        if (e.world == null || !e.world.isClient || MAP.isEmpty()) {
            return;
        }
        final S s = MAP.get(e.getNetworkId());
        if (s != null && s.n > 0 && ours(e)) {
            place(e, s, tickTime() + TICK);
        }
    }

    private static void place(Entity e, S s, long t) {
        show(s, t, OUT);
        e.setPosition(OUT[0], OUT[1], OUT[2]);
        e.velocityX = e.velocityY = e.velocityZ = 0.0;
        e.yaw = (float) (OUT[3] % 360.0);
        e.pitch = (float) OUT[4];
        if (s.hn > 0 && e instanceof LivingEntity) {
            ((LivingEntity) e).headYaw = (float) (OUT[5] % 360.0);
        }
    }

    private static final it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap SWING =
            new it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap();
    public static long pendingSwing;

    public static void swing(int id) {
        final long at = pendingSwing != 0L ? pendingSwing : System.nanoTime();
        pendingSwing = 0L;
        if (!on()) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        final Entity e = mc.world == null ? null : mc.world.getEntity(id);
        if (!(e instanceof LivingEntity) || e == mc.player) {
            return;
        }
        final long len = swingLen((LivingEntity) e), start = SWING.get(id);
        if (start != 0L && at - start < len / 2 && at >= start) {
            return;
        }
        if (SWING.size() > 256) {
            SWING.clear();
        }
        SWING.put(id, at);
    }

    private static long swingLen(LivingEntity e) {
        return (long)
                (((dev.apex.mixin.SwingAccessor) e).nyxel$swingTicks() * NetClock.tickLen * 1.0e9);
    }

    public static float swingProgress(LivingEntity e) {
        if (!on() || SWING.isEmpty()) {
            return -1.0F;
        }
        final long start = SWING.get(e.getNetworkId());
        if (start == 0L) {
            return -1.0F;
        }
        final long len = swingLen(e), d = now() + FrameStats.presentNs() - start;
        if (d < 0L) {
            return 0.0F;
        }
        if (d >= len) {
            if (e.handSwinging && d < 2 * len) {
                return 0.0F;
            }
            SWING.remove(e.getNetworkId());
            return -1.0F;
        }
        return (float) d / len;
    }

    public static int tracked() {
        return MAP.size();
    }

    private static Entity last;
    private static float lastPt = Float.NaN;
    private static long lastFrame;
    private static double cx, cy, cz;

    private static void correct(Entity e, float pt) {
        if (e == last && pt == lastPt && frameNow == lastFrame) {
            return;
        }
        last = e;
        lastPt = pt;
        lastFrame = frameNow;
        cx = cy = cz = 0.0;
        if (!on()) {
            return;
        }
        final S s = MAP.get(e.getNetworkId());
        if (s == null || s.n == 0 || e.vehicle != null) {
            return;
        }
        show(s, frameNow, OUT);
        final double vx = e.prevTickX + (e.x - e.prevTickX) * pt,
                vy = e.prevTickY + (e.y - e.prevTickY) * pt,
                vz = e.prevTickZ + (e.z - e.prevTickZ) * pt;
        final double dx = OUT[0] - vx, dy = OUT[1] - vy, dz = OUT[2] - vz;
        if (dx * dx + dy * dy + dz * dz < SNAP) {
            cx = dx;
            cy = dy;
            cz = dz;
        }
    }

    public static double dx(Entity e, float pt) {
        correct(e, pt);
        return cx;
    }

    public static double dy(Entity e, float pt) {
        correct(e, pt);
        return cy;
    }

    public static double dz(Entity e, float pt) {
        correct(e, pt);
        return cz;
    }
}
