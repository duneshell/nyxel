package dev.apex.misc;

import java.util.concurrent.ConcurrentHashMap;

public final class PacketTrack {
    private PacketTrack() {}

    static final class Track {
        volatile int dx, dy, dz;
        volatile boolean abs;
        volatile int absX, absY, absZ;
        volatile boolean hasYaw, hasHead;
        volatile float yaw, headYaw;
        volatile long at;
        int pendingCount;
        volatile long swingAt, hurtAt, flagsAt, removedAt;
        volatile int flags;
    }

    public static void animation(int id, int action) {
        if (action != 0 && action != 1) {
            return;
        }
        final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
        final boolean net = onNetwork();
        if (action == 0) {
            t.swingAt = net ? System.nanoTime() : 0L;
        } else {
            t.hurtAt = net ? System.nanoTime() : 0L;
        }
    }

    public static void event(int id, byte ev) {
        if (ev == 2) {
            animation(id, 1);
        }
    }

    public static void data(int id, java.util.List<?> entries) {
        if (entries == null) {
            return;
        }
        for (Object o : entries) {
            if (o instanceof net.minecraft.entity.data.DataTracker.Entry) {
                final net.minecraft.entity.data.DataTracker.Entry e =
                        (net.minecraft.entity.data.DataTracker.Entry) o;
                if (e.getAttribute() == 0 && e.getValue() instanceof Byte) {
                    final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
                    if (onNetwork()) {
                        t.flags = (Byte) e.getValue();
                        t.flagsAt = System.nanoTime();
                    } else {
                        t.flagsAt = 0L;
                    }
                }
            }
        }
    }

    public static void removed(int[] ids) {
        if (ids == null) {
            return;
        }
        final boolean net = onNetwork();
        for (int id : ids) {
            final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
            t.removedAt = net ? System.nanoTime() : 0L;
        }
    }

    static final class BlockChange {
        final net.minecraft.util.math.BlockPos pos;
        final Object state;
        final long at;

        BlockChange(net.minecraft.util.math.BlockPos pos, Object state, long at) {
            this.pos = pos;
            this.state = state;
            this.at = at;
        }
    }

    static final ConcurrentHashMap<Long, BlockChange> BLOCKS = new ConcurrentHashMap<>();
    static final ConcurrentHashMap<Long, long[]> CHESTS = new ConcurrentHashMap<>();

    static int chestViewers(long pos, long since) {
        final long[] v = CHESTS.get(pos);
        return v != null && v[1] > since ? (int) v[0] : -1;
    }

    public static void block(net.minecraft.util.math.BlockPos pos, Object state) {
        if (pos == null) {
            return;
        }
        final long k = pos.toLong();
        if (onNetwork()) {
            BLOCKS.put(k, new BlockChange(pos, state, System.nanoTime()));
        } else {
            BLOCKS.remove(k);
        }
    }

    public static void blockEvent(net.minecraft.util.math.BlockPos pos, int type, int data) {
        if (pos == null || type != 1) {
            return;
        }
        final long k = pos.toLong();
        if (onNetwork()) {
            CHESTS.put(k, new long[] {data, System.nanoTime()});
        } else {
            CHESTS.remove(k);
        }
    }

    static final java.util.concurrent.ConcurrentLinkedQueue<Object[]> CHAT =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    static volatile String actionBar;
    static volatile long actionBarAt;
    static volatile String title, subtitle;
    static volatile long titleAt;
    static volatile int titleIn = 10, titleStay = 70, titleOut = 20;
    static volatile boolean titleCleared;

    public static void chat(String text, int type) {
        if (text == null) {
            return;
        }
        if (onNetwork()) {
            if (type == 2) {
                actionBar = text;
                actionBarAt = System.nanoTime();
            } else {
                CHAT.add(new Object[] {text, System.nanoTime()});
            }
        } else if (type == 2) {
            actionBar = null;
        } else {
            CHAT.poll();
        }
    }

    public static void title(int kind, String text, int in, int stay, int out) {
        if (!onNetwork()) {
            title = null;
            subtitle = null;
            titleCleared = false;
            return;
        }
        switch (kind) {
            case 0:
                title = text;
                titleAt = System.nanoTime();
                titleCleared = false;
                break;
            case 1:
                subtitle = text;
                break;
            case 2:
                titleIn = in;
                titleStay = stay;
                titleOut = out;
                break;
            default:
                title = null;
                subtitle = null;
                titleCleared = true;
                titleAt = System.nanoTime();
                break;
        }
    }

    static boolean gone(int id) {
        final Track t = TRACKS.get(id);
        return t != null && t.removedAt != 0L;
    }

    static final ConcurrentHashMap<Integer, Track> TRACKS = new ConcurrentHashMap<>();
    private static volatile Thread game;

    public static void gameThread(Thread t) {
        game = t;
    }

    private static boolean onNetwork() {
        final Thread g = game;
        return g != null && Thread.currentThread() != g;
    }

    public static void move(int id, int dx, int dy, int dz, boolean angles, byte yaw) {
        final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
        synchronized (t) {
            if (onNetwork()) {
                t.dx += dx;
                t.dy += dy;
                t.dz += dz;
                if (angles) {
                    t.hasYaw = true;
                    t.yaw = yaw * 360.0F / 256.0F;
                }
                t.pendingCount++;
                t.at = System.nanoTime();
            } else {
                if (t.pendingCount > 0) {
                    t.dx -= dx;
                    t.dy -= dy;
                    t.dz -= dz;
                    t.pendingCount--;
                }
                done(t);
            }
        }
    }

    public static void teleport(int id, int x, int y, int z, byte yaw) {
        final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
        synchronized (t) {
            if (onNetwork()) {
                t.abs = true;
                t.absX = x;
                t.absY = y;
                t.absZ = z;
                t.dx = t.dy = t.dz = 0;
                t.hasYaw = true;
                t.yaw = yaw * 360.0F / 256.0F;
                t.pendingCount++;
                t.at = System.nanoTime();
            } else {
                if (t.pendingCount > 0) {
                    t.pendingCount--;
                }
                done(t);
            }
        }
    }

    public static void head(int id, byte headYaw) {
        final Track t = TRACKS.computeIfAbsent(id, k -> new Track());
        synchronized (t) {
            if (onNetwork()) {
                t.hasHead = true;
                t.headYaw = headYaw * 360.0F / 256.0F;
                t.at = System.nanoTime();
            } else {
                t.hasHead = false;
            }
        }
    }

    private static void done(Track t) {
        if (t.pendingCount <= 0) {
            t.pendingCount = 0;
            t.dx = t.dy = t.dz = 0;
            t.abs = false;
            t.hasYaw = false;
        }
    }

    static double[] target(int id, int px, int py, int pz) {
        final Track t = TRACKS.get(id);
        if (t == null) {
            return null;
        }
        synchronized (t) {
            if (t.pendingCount <= 0) {
                return null;
            }
            final int bx = t.abs ? t.absX : px, by = t.abs ? t.absY : py, bz = t.abs ? t.absZ : pz;
            return new double[] {(bx + t.dx) / 32.0, (by + t.dy) / 32.0, (bz + t.dz) / 32.0, t.at};
        }
    }

    static Track get(int id) {
        return TRACKS.get(id);
    }

    public static void clear() {
        TRACKS.clear();
        BLOCKS.clear();
        CHESTS.clear();
        CHAT.clear();
    }
}
