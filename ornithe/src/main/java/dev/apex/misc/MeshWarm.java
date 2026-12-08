package dev.apex.misc;

import dev.apex.mc.McHost;
import dev.apex.terrain.Mesh;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;

final class MeshWarm {
    private MeshWarm() {}

    private static boolean started;
    private static final int CX = 400000, CZ = 400000, SY = 4;
    private static final int[] BLOCKS = {
        1, 2, 3, 12, 13, 17, 18, 20, 31, 37, 38, 44, 50, 53, 79, 81, 85, 102, 106, 9
    };

    static void start(World world) {
        if (started) {
            return;
        }
        started = true;
        final Thread t = new Thread(() -> run(world), "Nyxel-MeshWarm");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void run(World world) {
        try {
            final McHost host = new McHost(world);
            final WorldChunk[] ch = new WorldChunk[9];
            final char[][] states = new char[9][];
            for (int i = 0; i < 9; i++) {
                ch[i] = new WorldChunk(world, CX + i % 3 - 1, CZ + i / 3 - 1);
                final WorldChunkSection[] secs = new WorldChunkSection[16];
                final WorldChunkSection s = new WorldChunkSection(SY << 4, true);
                final char[] st = new char[4096];
                for (int k = 0; k < 4096; k++) {
                    final int y = k >> 8;
                    st[k] = (char) (y < 6 ? 1 << 4 : y < 9 ? 3 << 4 : y == 9 ? 2 << 4 : 0);
                }
                s.setBlockStates(st);
                secs[SY] = s;
                ch[i].setSections(secs);
                states[i] = st;
            }
            final ArrayList<Object> none = new ArrayList<>();
            for (int r = 0; r < 4000; r++) {
                final Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.world != null) {
                    break;
                }
                final char[] st = states[4];
                for (int k = 0; k < 24; k++) {
                    final int at = (r * 977 + k * 331) & 4095;
                    final int y = at >> 8;
                    st[at] =
                            y > 9
                                    ? (char) (BLOCKS[(r + k) % BLOCKS.length] << 4 | (k & 3))
                                    : y == 9 ? (char) (2 << 4) : st[at];
                }
                final Mesh out = new Mesh();
                out.gpuAllowed = (r & 1) == 0;
                final Object snap = host.snapshot(ch, CX, SY, CZ, false, none);
                try {
                    host.build(snap, CX, SY, CZ, out, CX * 16 + 8, SY * 16 + 8, CZ * 16 + 8);
                } finally {
                    host.release(snap);
                }
                Thread.sleep(25L);
            }
        } catch (Throwable ignored) {
        }
    }
}
