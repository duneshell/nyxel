package dev.apex.cull;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.EndPortalBlockEntity;
import net.minecraft.block.entity.MovingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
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
                if (e.removed
                        || e == view
                        || e.vehicle != null
                        || e.rider != null
                        || (e instanceof PlayerEntity)) {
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
                double m =
                        0.2 + Math.abs(e.velocityX) + Math.abs(e.velocityY) + Math.abs(e.velocityZ);
                s.addEntity(
                        e,
                        bb.minX - m,
                        bb.minY - m,
                        bb.minZ - m,
                        bb.maxX + m,
                        bb.maxY + m,
                        bb.maxZ + m);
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
                if (p == null
                        || t.isRemoved()
                        || t instanceof BeaconBlockEntity
                        || t instanceof MovingBlockEntity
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
                s.addTile(
                        t, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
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
                if (Math.abs(ccx - lcx) < 0.004
                        && Math.abs(ccy - lcy) < 0.004
                        && Math.abs(ccz - lcz) < 0.004
                        && idx == lastPublished
                        && s.stamp == lastSnapStamp
                        && !this.incomplete) {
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
                boolean vis =
                        this.visible(
                                cx,
                                cy,
                                cz,
                                s.entBox[o],
                                s.entBox[o + 1],
                                s.entBox[o + 2],
                                s.entBox[o + 3],
                                s.entBox[o + 4],
                                s.entBox[o + 5]);
                this.apply((Cullable) (Object) e, vis, need, cx, cy, cz, s.tick, s.entBox, o);
            } else {
                int j = i - ne;
                BlockEntity t = s.tiles[j];
                if (t == null) {
                    continue;
                }
                int o = j * 6;
                boolean vis =
                        this.visible(
                                cx,
                                cy,
                                cz,
                                s.tileBox[o],
                                s.tileBox[o + 1],
                                s.tileBox[o + 2],
                                s.tileBox[o + 3],
                                s.tileBox[o + 4],
                                s.tileBox[o + 5]);
                this.apply((Cullable) (Object) t, vis, need, cx, cy, cz, s.tick, s.tileBox, o);
            }
        }
        this.cursor = (start + done) % total;
        this.incomplete = done < total;
    }

    private void apply(
            Cullable c,
            boolean visible,
            int need,
            double cx,
            double cy,
            double cz,
            int tick,
            double[] box,
            int o) {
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
            c.apex$testedBox(box, o);
            c.apex$setCulled(true);
        }
    }

    private boolean visible(
            double cx,
            double cy,
            double cz,
            double x0,
            double y0,
            double z0,
            double x1,
            double y1,
            double z1) {
        return Occlusion.visible(
                this.cache::opaque, cx, cy, cz, x0, y0, z0, x1, y1, z1, CullTrust.TOLERANCE);
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
