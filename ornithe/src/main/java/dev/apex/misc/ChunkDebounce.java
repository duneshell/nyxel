package dev.apex.misc;

import net.minecraft.client.render.world.RenderChunk;

import java.util.ArrayList;
import java.util.Set;

public final class ChunkDebounce {
    private static final long WINDOW = 180_000_000L;
    private static final ArrayList<RenderChunk> held = new ArrayList<>();
    private static final ArrayList<Long> due = new ArrayList<>();

    private ChunkDebounce() {
    }

    public static boolean absorb(RenderChunk rc) {
        final RcStamp s = (RcStamp) rc;
        final long now = System.nanoTime();
        if (s.apex$deferred()) {
            return true;
        }
        final long last = s.apex$last();
        if (last != 0L && now - last < WINDOW) {
            s.apex$setDeferred(true);
            held.add(rc);
            due.add(last + WINDOW);
            return true;
        }
        s.apex$setLast(now);
        return false;
    }

    public static void release(Set<RenderChunk> pending) {
        if (held.isEmpty()) {
            return;
        }
        final long now = System.nanoTime();
        for (int i = held.size() - 1; i >= 0; i--) {
            if (now - due.get(i) >= 0L) {
                final RenderChunk rc = held.remove(i);
                due.remove(i);
                ((RcStamp) rc).apex$setDeferred(false);
                pending.add(rc);
            }
        }
    }

    public static void clear() {
        for (int i = 0; i < held.size(); i++) {
            ((RcStamp) held.get(i)).apex$setDeferred(false);
        }
        held.clear();
        due.clear();
    }
}
