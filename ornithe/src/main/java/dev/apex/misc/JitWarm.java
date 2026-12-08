package dev.apex.misc;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.client.Minecraft;

public final class JitWarm {
    private JitWarm() {}

    private static boolean started;
    private static final boolean[] OFF = new boolean[10];
    private static volatile int sink;

    public static void start() {
        if (started) {
            return;
        }
        started = true;
        try {
            java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments();
        } catch (Throwable ignored) {
        }
        final Thread t = new Thread(JitWarm::run, "Nyxel-JitWarm");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void gameKernels() {
        try {
            for (int w = 0; w < 600; w++) {
                final Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.world != null) {
                    return;
                }
                if (mc != null && mc.screen != null) {
                    break;
                }
                Thread.sleep(50L);
            }
            int rounds = 0;
            while (rounds < 4000) {
                final Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.world != null) {
                    break;
                }
                final long end = System.nanoTime() + 5_000_000L;
                do {
                    gameKernel(0, rounds);
                    gameKernel(1, rounds);
                } while (System.nanoTime() < end);
                rounds++;
                Thread.sleep(8L);
            }
            warmSec = null;
            warmStates = null;
            warmChunk = null;
        } catch (Throwable t) {
        }
    }

    private static final boolean[] GAME_OFF = new boolean[2];

    private static final class WarmChunk extends net.minecraft.world.chunk.WorldChunk {
        WarmChunk(int x) {
            super(null, x, 0);
        }

        void heights() {
            this.populateHeightmap();
        }
    }

    private static net.minecraft.world.chunk.WorldChunkSection warmSec;
    private static char[] warmStates;
    private static WarmChunk warmChunk;

    private static void gameKernel(int id, int round) {
        if (GAME_OFF[id]) {
            return;
        }
        try {
            if (id == 0) {
                if (warmSec == null) {
                    warmSec = new net.minecraft.world.chunk.WorldChunkSection(0, true);
                    warmStates = new char[4096];
                    for (int i = 0; i < warmStates.length; i++) {
                        final int y = i >> 8;
                        warmStates[i] =
                                (char)
                                        (y > 9
                                                ? 0
                                                : y > 7
                                                        ? (2 << 4)
                                                        : y > 4 ? (3 << 4) : ((1 + (i & 1)) << 4));
                        if ((i & 0xFF) == 7 && y > 10) {
                            warmStates[i] = (char) (18 << 4);
                        }
                    }
                    warmSec.setBlockStates(warmStates);
                }
                final int at = (round * 37) & 4095;
                warmStates[at] = warmStates[at] == 0 ? (char) (1 << 4) : 0;
                warmSec.validateBlockCounters();
                sink += warmSec.isEmpty() ? 1 : 0;
            } else {
                if (warmChunk == null) {
                    warmChunk = new WarmChunk(0);
                    final net.minecraft.world.chunk.WorldChunkSection[] secs =
                            new net.minecraft.world.chunk.WorldChunkSection[16];
                    for (int k = 0; k < 4; k++) {
                        final net.minecraft.world.chunk.WorldChunkSection sec =
                                new net.minecraft.world.chunk.WorldChunkSection(k << 4, true);
                        final char[] st = new char[4096];
                        java.util.Arrays.fill(st, (char) ((1 + (k & 1)) << 4));
                        sec.setBlockStates(st);
                        secs[k] = sec;
                    }
                    warmChunk.setSections(secs);
                }
                try {
                    warmChunk.heights();
                } catch (NullPointerException noWorld) {
                }
            }
        } catch (Throwable t) {
            GAME_OFF[id] = true;
        }
    }

    private static void run() {
        try {
            gameKernels();
            Thread.sleep(20000L);
            int rounds = 0;
            while (rounds < 2400) {
                final Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.world != null) {
                    break;
                }
                final long end = System.nanoTime() + 3_000_000L;
                int k = 0;
                do {
                    kernel(k++ % 10, rounds);
                } while (System.nanoTime() < end);
                rounds++;
                Thread.sleep(rounds < 600 ? 15L : 60L);
            }
        } catch (Throwable t) {
        }
    }

    private static void kernel(int id, int round) {
        if (OFF[id]) {
            return;
        }
        try {
            switch (id) {
                case 0:
                    matrices(round);
                    break;
                case 1:
                    maps(round);
                    break;
                case 2:
                    quads(round);
                    break;
                case 3:
                    hashing(round);
                    break;
                case 4:
                    compression(round);
                    break;
                case 5:
                    frustum(round);
                    break;
                case 6:
                    maps(round + 7);
                    break;
                case 8:
                    visibility(round);
                    break;
                case 9:
                    lookups(round);
                    break;
                default:
                    matrices(round + 3);
                    break;
            }
        } catch (Throwable t) {
            OFF[id] = true;
        }
    }

    private static void mul(float[] a, float[] b, float[] o) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float t = 0f;
                for (int k = 0; k < 4; k++) {
                    t += a[k * 4 + r] * b[c * 4 + k];
                }
                o[c * 4 + r] = t;
            }
        }
    }

    private static float[] perspective(float fov, float aspect, float near, float far, int r) {
        final float f = (float) (1.0 / Math.tan(fov * 0.5));
        final float[] m = new float[16];
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) / (near - far);
        m[11] = -1f;
        m[14] = 2f * far * near / (near - far);
        final float c = (float) Math.cos(r * 0.01f), s = (float) Math.sin(r * 0.01f);
        final float[] rot = {c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, r, -64f, -r, 1f};
        final float[] out = new float[16];
        mul(m, rot, out);
        return out;
    }

    private static void matrices(int r) {
        final float[] a = perspective(1.2f + (r & 7) * 0.01f, 1.78f, 0.05f, 512f, r),
                b = perspective(0.9f, 1f, 0.1f, 64f, r + 1);
        final float[] c = new float[16];
        mul(a, b, c);
        final float x = r, y = 70f, z = r * 2f;
        final float w = c[3] * x + c[7] * y + c[11] * z + c[15];
        sink += (int) ((c[0] * x + c[4] * y + c[8] * z + c[12]) / (w == 0f ? 1f : w) + c[5]);
    }

    private static void frustum(int r) {
        final float[] m = perspective(1.3f, 1.78f, 0.05f, 400f, r);
        final float[] pl = new float[24];
        for (int i = 0; i < 3; i++) {
            for (int sgn = 0; sgn < 2; sgn++) {
                final float k = sgn == 0 ? 1f : -1f;
                final int p = (i * 2 + sgn) * 4;
                pl[p] = m[3] + k * m[i];
                pl[p + 1] = m[7] + k * m[4 + i];
                pl[p + 2] = m[11] + k * m[8 + i];
                pl[p + 3] = m[15] + k * m[12 + i];
            }
        }
        int n = 0;
        for (int i = 0; i < 24; i++) {
            final float mx = i * 16f - 200f, my = 0f, mz = r - 200f;
            boolean in = true;
            for (int p = 0; p < 6 && in; p++) {
                final float px = pl[p * 4] >= 0 ? mx + 16 : mx,
                        py = pl[p * 4 + 1] >= 0 ? my + 16 : my,
                        pz = pl[p * 4 + 2] >= 0 ? mz + 16 : mz;
                in = pl[p * 4] * px + pl[p * 4 + 1] * py + pl[p * 4 + 2] * pz + pl[p * 4 + 3] >= 0;
            }
            if (in) {
                n++;
            }
        }
        sink += n;
    }

    private static net.minecraft.client.render.Culler warmCuller;
    private static net.minecraft.entity.Entity[] warmEntities;

    private static void visibility(int r) throws Exception {
        if (warmCuller == null) {
            final Object c =
                    new net.minecraft.client.render.FrustumCuller(
                            new net.minecraft.client.render.FrustumData());
            final net.minecraft.entity.Entity[] es = new net.minecraft.entity.Entity[3];
            es[0] =
                    (net.minecraft.entity.Entity)
                            net.minecraft.entity.living.ArmorStandEntity.class
                                    .getConstructor(net.minecraft.world.World.class)
                                    .newInstance((Object) null);
            es[1] =
                    (net.minecraft.entity.Entity)
                            net.minecraft.entity.ItemEntity.class
                                    .getConstructor(net.minecraft.world.World.class)
                                    .newInstance((Object) null);
            warmEntities = es;
            warmCuller = (net.minecraft.client.render.Culler) c;
        }
        final dev.apex.mixin.FrustumCullerAccessor acc =
                (dev.apex.mixin.FrustumCullerAccessor) (Object) warmCuller;
        final float[][] pl = acc.apex$frustum().frustum;
        final float[] m = perspective(1.2f + (r & 7) * 0.02f, 1.78f, 0.05f, 400f, r);
        for (int i = 0; i < 3; i++) {
            for (int sgn = 0; sgn < 2; sgn++) {
                final float k = sgn == 0 ? 1f : -1f;
                final float[] p = pl[i * 2 + sgn];
                p[0] = m[3] + k * m[i];
                p[1] = m[7] + k * m[4 + i];
                p[2] = m[11] + k * m[8 + i];
                p[3] = m[15] + k * m[12 + i];
            }
        }
        int n = 0;
        for (int i = 0; i < 64; i++) {
            final net.minecraft.entity.Entity e = warmEntities[i & 1];
            e.x = (i * 7 % 96) - 48 + (r & 3);
            e.y = (i * 5 % 40) - 10;
            e.z = (i * 11 % 96) - 48;
            if (Visibility.defaultTest(e, warmCuller, 0.0, 0.0, 0.0)) {
                n++;
            }
        }
        sink += n;
    }

    private static void lookups(int r) {
        final java.util.HashMap<String, Integer> widths = new java.util.HashMap<String, Integer>();
        final java.util.HashMap<Object, Object> byClass = new java.util.HashMap<Object, Object>();
        final Class<?>[] keys = {
            String.class, Integer.class, Long.class, Object.class, Number.class, CharSequence.class
        };
        int n = 0;
        for (int i = 0; i < 128; i++) {
            final String s = "name" + ((i + r) & 63);
            Integer w = widths.get(s);
            if (w == null) {
                widths.put(s, s.length() * 6);
            } else {
                n += w;
            }
            final Object key = keys[i % keys.length];
            final Object v = byClass.get(key);
            if (v == null) {
                byClass.put(key, s);
            } else {
                n += v.hashCode() & 1;
            }
        }
        sink += n + widths.size() + byClass.size();
    }

    private static void maps(int r) {
        final Long2ObjectOpenHashMap<Object> map = new Long2ObjectOpenHashMap<Object>();
        final LongOpenHashSet set = new LongOpenHashSet();
        final Object o = new Object();
        for (int i = 0; i < 256; i++) {
            final long key = ((long) (i + r) << 32) | (long) (i * 31 & 0xFFFF);
            map.put(key, o);
            set.add(key);
        }
        int n = 0;
        for (int i = 0; i < 256; i++) {
            final long key = ((long) (i + r) << 32) | (long) (i * 31 & 0xFFFF);
            if (map.get(key) != null && set.contains(key)) {
                n++;
            }
            if ((i & 3) == 0) {
                map.remove(key);
                set.remove(key);
            }
        }
        sink += n + map.size() + set.size();
    }

    private static void quads(int r) {
        final int[] v = new int[28];
        for (int i = 0; i < 4; i++) {
            v[i * 7] = Float.floatToRawIntBits((i & 1) == 0 ? 0f : 1f);
            v[i * 7 + 1] = Float.floatToRawIntBits((i & 2) == 0 ? 0f : 1f);
            v[i * 7 + 2] = Float.floatToRawIntBits(1f);
            v[i * 7 + 3] = 0xFFFFFFFF;
        }
        final float[] fs = new float[12];
        final boolean[] bits = new boolean[2];
        for (int d = 0; d < 6; d++) {
            AoMath.faceShape((r & 1) == 0, v, d, fs, bits);
            AoMath.mulColor(v, 0, d & 3, 0.8f, 0.7f, 0.6f);
            AoMath.shift(v, 0, 0.0, 0.0, 0.0);
            sink += AoMath.blend(0x00F000F0, 0x00A000A0, 0x00500050, r & 0xFF);
        }
    }

    private static void hashing(int r) {
        final byte[] b = ("OfflinePlayer:name" + (r & 1023)).getBytes();
        sink += UUID.nameUUIDFromBytes(b).hashCode();
        final CRC32 crc = new CRC32();
        crc.update(b, 0, b.length);
        sink += (int) crc.getValue();
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 24; i++) {
            sb.append(i * r).append(':');
        }
        sink += sb.toString().hashCode();
    }

    private static void compression(int r) {
        final byte[] data = new byte[2048];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) ((i >> 4) + (r & 3));
        }
        final Deflater d = new Deflater(1);
        d.setInput(data);
        d.finish();
        final byte[] z = new byte[4096];
        final int n = d.deflate(z);
        d.end();
        final Inflater in = new Inflater();
        in.setInput(z, 0, n);
        final byte[] back = new byte[2048];
        try {
            sink += in.inflate(back);
        } catch (java.util.zip.DataFormatException e) {
            sink++;
        } finally {
            in.end();
        }
    }
}
