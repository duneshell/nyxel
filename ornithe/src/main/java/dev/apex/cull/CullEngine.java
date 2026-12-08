package dev.apex.cull;

import java.util.List;
import java.util.concurrent.locks.LockSupport;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.block.entity.EndPortalBlockEntity;
import net.minecraft.block.entity.MovingBlockEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class CullEngine {
    public static final CullEngine I = new CullEngine();

    private final Snapshot[] snaps = {new Snapshot(), new Snapshot()};
    private volatile int published = -1;
    private volatile int workerUsing = -1;

    private volatile double camX, camY, camZ;
    private volatile boolean active;
    private volatile World world;

    private Thread thread;
    private volatile boolean failed;

    private final OpacityCache cache = new OpacityCache();

    private CullEngine() {}

    public void start() {
        if (this.thread != null) {
            return;
        }
        this.thread = new Thread(this::run, "Apex-Cull");
        this.thread.setDaemon(true);
        this.thread.setPriority(Thread.NORM_PRIORITY - 1);
        this.thread.start();
    }

    public double camX() {
        return this.camX;
    }

    public double camY() {
        return this.camY;
    }

    public double camZ() {
        return this.camZ;
    }

    public boolean isActive() {
        return this.active;
    }

    public void updateCamera(Entity view, float pt) {
        if (this.failed || view == null) {
            this.active = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.perspective != 0 || mc.world == null) {
            this.active = false;
            return;
        }
        this.camX = view.prevX + (view.x - view.prevX) * pt;
        this.camY = view.prevY + (view.y - view.prevY) * pt + view.getEyeHeight();
        this.camZ = view.prevZ + (view.z - view.prevZ) * pt;
        this.active = true;
    }

    public void onTick(Minecraft mc) {
        if (this.failed) {
            return;
        }
        World w = mc.world;
        Entity view = mc.getCamera();
        if (w == null || view == null) {
            this.active = false;
            this.world = null;
            return;
        }
        int idx = this.published == 0 ? 1 : 0;
        if (this.workerUsing == idx) {
            return;
        }
        Snapshot s = this.snaps[idx];
        s.clear();

        double maxD = ApexConfig.cullMaxDistance;
        double minD = ApexConfig.cullMinDistance;
        double maxD2 = maxD * maxD;
        double minD2 = minD * minD;
        double vx = view.x, vy = view.y, vz = view.z;
        double maxSize = ApexConfig.cullMaxSize;

        {
            List<Entity> list = w.entities;
            for (int i = 0, n = list.size(); i < n; i++) {
                Entity e;
                try {
                    e = list.get(i);
                } catch (IndexOutOfBoundsException ex) {
                    break;
                }
                if (e == null) {
                    continue;
                }
                Cullable c = (Cullable) (Object) e;
                if (e.removed || e == view || e.vehicle != null || e.rider != null
                        || (e instanceof PlayerEntity) || NameTag.drawn(e)) {
                    c.apex$setCulled(false);
                    continue;
                }
                Box bb = e.getShape();
                if (bb == null) {
                    c.apex$setCulled(false);
                    continue;
                }
                double dx = e.x - vx, dy = e.y - vy, dz = e.z - vz;
                double d2 = dx * dx + dy * dy + dz * dz;
                double sx = bb.maxX - bb.minX, sy = bb.maxY - bb.minY, sz = bb.maxZ - bb.minZ;
                if (d2 < minD2 || d2 > maxD2 || sx > maxSize || sy > maxSize || sz > maxSize) {
                    c.apex$setCulled(false);
                    continue;
                }
                double m = 0.2 + Math.abs(e.velocityX) + Math.abs(e.velocityY) + Math.abs(e.velocityZ);
                s.addEntity(e, bb.minX - m, bb.minY - m, bb.minZ - m, bb.maxX + m, bb.maxY + m, bb.maxZ + m);
            }
        }

        {
            List<BlockEntity> list = w.blockEntities;
            for (int i = 0, n = list.size(); i < n; i++) {
                BlockEntity t;
                try {
                    t = list.get(i);
                } catch (IndexOutOfBoundsException ex) {
                    break;
                }
                if (t == null) {
                    continue;
                }
                Cullable c = (Cullable) (Object) t;
                BlockPos p = t.getPos();
                if (p == null || t.isRemoved() || t instanceof BeaconBlockEntity || t instanceof MovingBlockEntity
                        || t instanceof EndPortalBlockEntity) {
                    c.apex$setCulled(false);
                    continue;
                }
                double dx = p.getX() + 0.5 - vx, dy = p.getY() + 0.5 - vy, dz = p.getZ() + 0.5 - vz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 < minD2 || d2 > maxD2) {
                    c.apex$setCulled(false);
                    continue;
                }
                s.addTile(t, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
            }
        }

        this.world = w;
        s.stamp++;
        s.tick = Apex.tick;
        this.published = idx;
        LockSupport.unpark(this.thread);
    }

    private void run() {
        double lcx = Double.NaN, lcy = 0, lcz = 0;
        long lastSnapStamp = -1;
        int lastPublished = -2;
        int errors = 0;
        while (true) {
            try {
                LockSupport.parkNanos(ApexConfig.cullIntervalMs * 1_000_000L);
                if (!this.active || this.world == null) {
                    continue;
                }
                int idx = this.published;
                if (idx < 0) {
                    continue;
                }
                this.workerUsing = idx;
                if (this.published != idx) {
                    this.workerUsing = -1;
                    continue;
                }
                Snapshot s = this.snaps[idx];
                final double ccx = this.camX, ccy = this.camY, ccz = this.camZ;
                if (Math.abs(ccx - lcx) < 0.004 && Math.abs(ccy - lcy) < 0.004 && Math.abs(ccz - lcz) < 0.004
                        && idx == lastPublished && s.stamp == lastSnapStamp && !this.incomplete) {
                    this.workerUsing = -1;
                    continue;
                }
                this.pass(s, this.world);
                lcx = ccx;
                lcy = ccy;
                lcz = ccz;
                lastPublished = idx;
                lastSnapStamp = s.stamp;
                this.workerUsing = -1;
                errors = 0;
            } catch (Throwable t) {
                this.workerUsing = -1;
                if (++errors >= 5) {
                    this.failed = true;
                    this.active = false;
                    Apex.LOG.error("Culling worker disabled after repeated errors", t);
                    return;
                }
            }
        }
    }

    private int cursor;
    private volatile boolean incomplete;

    private void pass(Snapshot s, World w) {
        final long t0 = System.nanoTime();
        final double cx = this.camX, cy = this.camY, cz = this.camZ;
        this.cache.refresh(w, t0, 100_000_000L);
        final int need = ApexConfig.cullHysteresis;
        final long budget = dev.apex.misc.Cadence.scaled(ApexConfig.cullBudgetMicros * 1000L);
        final int ne = s.entCount, nt = s.tileCount;
        final int total = ne + nt;
        if (total == 0) {
            this.incomplete = false;
            return;
        }
        int start = this.cursor % total;
        int done = 0;
        for (int k = 0; k < total; k++) {
            int i = start + k;
            if (i >= total) {
                i -= total;
            }
            if ((k & 7) == 7 && System.nanoTime() - t0 > budget) {
                break;
            }
            done++;
            if (i < ne) {
                Entity e = s.ents[i];
                if (e == null) {
                    continue;
                }
                int o = i * 6;
                boolean vis = this.visible(cx, cy, cz, s.entBox[o], s.entBox[o + 1], s.entBox[o + 2],
                        s.entBox[o + 3], s.entBox[o + 4], s.entBox[o + 5]);
                this.apply((Cullable) (Object) e, vis, need, cx, cy, cz, s.tick);
            } else {
                int j = i - ne;
                BlockEntity t = s.tiles[j];
                if (t == null) {
                    continue;
                }
                int o = j * 6;
                boolean vis = this.visible(cx, cy, cz, s.tileBox[o], s.tileBox[o + 1], s.tileBox[o + 2],
                        s.tileBox[o + 3], s.tileBox[o + 4], s.tileBox[o + 5]);
                this.apply((Cullable) (Object) t, vis, need, cx, cy, cz, s.tick);
            }
        }
        this.cursor = (start + done) % total;
        this.incomplete = done < total;
    }

    private void apply(Cullable c, boolean visible, int need, double cx, double cy, double cz, int tick) {
        if (visible) {
            c.apex$setHiddenPasses(0);
            if (c.apex$isCulled()) {
                c.apex$setCulled(false);
            }
            return;
        }
        int n = c.apex$hiddenPasses() + 1;
        c.apex$setHiddenPasses(n);
        if (n >= need) {
            c.apex$tested(cx, cy, cz, tick);
            c.apex$setCulled(true);
        }
    }

    private static final double[][] SAMPLES = {
            {0.5, 0.5, 0.5},
            {0.5, 0.92, 0.5}, {0.5, 0.08, 0.5},
            {0.08, 0.5, 0.5}, {0.92, 0.5, 0.5}, {0.5, 0.5, 0.08}, {0.5, 0.5, 0.92},
            {0.08, 0.08, 0.08}, {0.92, 0.08, 0.08}, {0.08, 0.08, 0.92}, {0.92, 0.08, 0.92},
            {0.08, 0.92, 0.08}, {0.92, 0.92, 0.08}, {0.08, 0.92, 0.92}, {0.92, 0.92, 0.92}
    };

    private boolean visible(double cx, double cy, double cz,
                            double x0, double y0, double z0, double x1, double y1, double z1) {
        if (cx >= x0 - 0.5 && cx <= x1 + 0.5 && cy >= y0 - 0.5 && cy <= y1 + 0.5 && cz >= z0 - 0.5 && cz <= z1 + 0.5) {
            return true;
        }
        int tx0 = floor(x0), ty0 = floor(y0), tz0 = floor(z0);
        int tx1 = floor(x1), ty1 = floor(y1), tz1 = floor(z1);
        double sx = x1 - x0, sy = y1 - y0, sz = z1 - z0;
        for (int i = 0; i < SAMPLES.length; i++) {
            double[] f = SAMPLES[i];
            if (this.clear(cx, cy, cz, x0 + sx * f[0], y0 + sy * f[1], z0 + sz * f[2],
                    tx0, ty0, tz0, tx1, ty1, tz1)) {
                return true;
            }
        }
        return false;
    }

    private boolean clear(double ox, double oy, double oz, double tx, double ty, double tz,
                          int bx0, int by0, int bz0, int bx1, int by1, int bz1) {
        double dx = tx - ox, dy = ty - oy, dz = tz - oz;
        int x = floor(ox), y = floor(oy), z = floor(oz);
        int stepX = dx > 0 ? 1 : (dx < 0 ? -1 : 0);
        int stepY = dy > 0 ? 1 : (dy < 0 ? -1 : 0);
        int stepZ = dz > 0 ? 1 : (dz < 0 ? -1 : 0);
        final double inf = Double.POSITIVE_INFINITY;
        double tDeltaX = stepX != 0 ? Math.abs(1.0 / dx) : inf;
        double tDeltaY = stepY != 0 ? Math.abs(1.0 / dy) : inf;
        double tDeltaZ = stepZ != 0 ? Math.abs(1.0 / dz) : inf;
        double tMaxX = stepX > 0 ? (x + 1 - ox) / dx : (stepX < 0 ? (ox - x) / -dx : inf);
        double tMaxY = stepY > 0 ? (y + 1 - oy) / dy : (stepY < 0 ? (oy - y) / -dy : inf);
        double tMaxZ = stepZ > 0 ? (z + 1 - oz) / dz : (stepZ < 0 ? (oz - z) / -dz : inf);

        int maxSteps = (int) (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) + 6;
        boolean first = true;
        for (int n = 0; n < maxSteps; n++) {
            if (x >= bx0 && x <= bx1 && y >= by0 && y <= by1 && z >= bz0 && z <= bz1) {
                return true;
            }
            if (!first && this.cache.opaque(x, y, z)) {
                return false;
            }
            first = false;
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    if (tMaxX > 1.0) {
                        return true;
                    }
                    x += stepX;
                    tMaxX += tDeltaX;
                } else {
                    if (tMaxZ > 1.0) {
                        return true;
                    }
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
            } else if (tMaxY < tMaxZ) {
                if (tMaxY > 1.0) {
                    return true;
                }
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                if (tMaxZ > 1.0) {
                    return true;
                }
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
        return true;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
