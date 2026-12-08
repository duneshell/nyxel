package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.font.FontBatch;
import dev.apex.model.ModelBatch;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

public final class StillCache {
    private StillCache() {}

    static final class E {
        int list;
        long key;
        long born;
        long[] pre;
        int[] di;
        long[] dv;
        final long[] lpre = new long[LegionState.SLOTS];
        int[] li = new int[0];
        long[] lv = new long[0];
        final float[] col = new float[4];
        int lastUse;
        int miss;
        int blockedUntil;
        boolean whole;
        boolean listed;
        long life = 10_000_000_000L;
        long lookKey;
        int lookSince;
        int depth;
        boolean colorSet;
    }

    public static final int NONE = 0, REPLAY = 1, RECORD = 2;
    private static final int WHOLE_PER_FRAME = 3, WHOLE_STABLE_FRAMES = 20;
    private static final java.util.ArrayList<E> WHOLE = new java.util.ArrayList<>();
    private static int wholeFrame, wholeLeft;
    private static long planNow;
    private static final long[] ltmp = new long[LegionState.SLOTS];

    private static final Map<Integer, E> MAP = new HashMap<>();
    private static boolean failed;
    private static boolean open;
    private static E cur;
    private static long[] tmpPost;

    public static boolean isOpen() {
        return open;
    }

    private static boolean glint(LivingEntity l) {
        ItemStack h = l.getStackInHand();
        if (h != null && h.hasEnchantments()) {
            return true;
        }
        for (int i = 0; i < 4; i++) {
            final ItemStack a = l.getArmor(i);
            if (a != null && a.hasEnchantments()) {
                return true;
            }
        }
        return false;
    }

    public static boolean layers(Entity e, float f1, float f2, float f4, float f5) {
        if (failed
                || !(e instanceof RemoteClientPlayerEntity)
                || !NpcCheck.isStill(e)
                || Tableau.capturing) {
            return false;
        }
        if (open) {
            abort();
        }
        if (glint((LivingEntity) e) || !GlMirror.ready()) {
            return false;
        }
        final int frame = PlayerLod.frame();
        final Integer id = e.getNetworkId();
        E s = MAP.get(id);
        if (s == null) {
            s = new E();
            MAP.put(id, s);
        }
        s.lastUse = frame;
        long key = NpcCheck.signature(e);
        key = key * 31 + Float.floatToIntBits(f1);
        key = key * 31 + Float.floatToIntBits(f2);
        key = key * 31 + Float.floatToIntBits(f4);
        key = key * 31 + Float.floatToIntBits(f5);
        return replayOrRecord(s, key, frame, true);
    }

    private static final Map<Long, E> SHAPES = new HashMap<>();

    private static boolean useHash = true;

    private static int hashUses, hashRecords, hashReplays;

    public static boolean shape(long key) {
        return shape(key, false);
    }

    public static boolean shape(long key, boolean trial) {
        if (failed || !GlMirror.ready()) {
            return false;
        }
        if (open) {
            abort();
        }
        if (useHash) {
            key = key * 0x9E3779B97F4A7C15L + GlMirror.stateHash();
            if (++hashUses >= 4096) {
                if (hashRecords * 2 > hashReplays) {
                    useHash = false;
                }
                hashUses = hashRecords = hashReplays = 0;
            }
        }
        final Long k = key;
        E s = SHAPES.get(k);
        if (s == null) {
            if (SHAPES.size() >= 12288) {
                return false;
            }
            s = new E();
            SHAPES.put(k, s);
        }
        final int frame = PlayerLod.frame();
        s.lastUse = frame;
        return replayOrRecord(s, key, frame, trial);
    }

    private static final Map<Long, Byte> LEG = new HashMap<>();
    private static long legKey, legMark;
    private static boolean legTry;

    public static void judge() {
        if (legTry) {
            legTry = false;
            LEG.put(legKey, (byte) (Legion.total() > legMark ? 1 : 2));
        }
    }

    private static boolean replayOrRecord(E s, long key, int frame, boolean trial) {
        judge();
        if (trial && Legion.on()) {
            final Byte st = LEG.get(key);
            if (st == null && LEG.size() < 16384) {
                legKey = key;
                legMark = Legion.total();
                legTry = true;
                return false;
            }
            if (st != null && st == 1) {
                return false;
            }
        }
        GuiEngine.flush();
        final long now = System.nanoTime();
        if (s.list != 0 && s.key == key && now - s.born < s.life) {
            if (GlMirror.same(s.pre)) {
                hashReplays++;
                replay(s);
                return true;
            }
            if (++s.miss >= 3) {
                s.miss = 0;
                s.born = 0L;
                s.blockedUntil = frame + 120;
            }
            return false;
        }
        if (frame < s.blockedUntil) {
            return false;
        }
        hashRecords++;
        start(s, key, now);
        return false;
    }

    private static void replay(E s) {
        try {
            GL11.glCallList(s.list);
            for (int i = 0; i < s.di.length; i++) {
                GlMirror.write(s.di[i], s.dv[i]);
            }
            for (int i = 0; i < s.li.length; i++) {
                LegionState.put(s.li[i], s.lv[i]);
            }
            if (s.colorSet) {
                FontBatch.r = s.col[0];
                FontBatch.g = s.col[1];
                FontBatch.b = s.col[2];
                FontBatch.a = s.col[3];
            }
            s.miss = 0;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Still-player cache failed and is switched off", t);
        }
    }

    private static final int[] SPARE = new int[256];
    private static int SPARE_N;

    private static void spare(int list) {
        if (SPARE_N < SPARE.length) {
            SPARE[SPARE_N++] = list;
        } else {
            GL11.glDeleteLists(list, 1);
        }
    }

    private static boolean start(E s, long key, long now) {
        try {
            if (s.pre == null) {
                s.pre = new long[GlMirror.count()];
            }
            GlMirror.snapshot(s.pre);
            LegionState.snapshot(s.lpre);
            if (s.list == 0) {
                s.list = SPARE_N > 0 ? SPARE[--SPARE_N] : GL11.glGenLists(1);
                if (s.list == 0) {
                    return false;
                }
            }
            GL11.glNewList(s.list, 4865);
            GlMirror.unsetColor();
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Still-player cache cannot record and is switched off", t);
            return false;
        }
        ModelBatch.hold++;
        StreamVbo.compileDepth++;
        open = true;
        cur = s;
        s.key = key;
        s.born = now;
        return true;
    }

    static E newWhole() {
        final E s = new E();
        s.whole = true;
        s.life = 12_000_000_000L + (System.identityHashCode(s) & 0xFFF) * 1_500_000L;
        return s;
    }

    static int wholePlan(E s, long look, int frame) {
        if (failed || !GlMirror.ready()) {
            return NONE;
        }
        if (open) {
            abort();
        }
        s.lastUse = frame;
        if (!s.listed) {
            s.listed = true;
            WHOLE.add(s);
        }
        if (s.lookKey != look) {
            s.lookKey = look;
            s.lookSince = frame;
        }
        GuiEngine.flush();
        final long now = System.nanoTime();
        planNow = now;
        if (s.list != 0 && s.key == look && now - s.born < s.life) {
            if (GlMirror.same(s.pre)) {
                return REPLAY;
            }
            if (++s.miss >= 6) {
                s.miss = 0;
                s.born = 0L;
                s.blockedUntil = frame + 60;
            }
            return NONE;
        }
        if (frame < s.blockedUntil || frame - s.lookSince < WHOLE_STABLE_FRAMES) {
            return NONE;
        }
        if (wholeFrame != frame) {
            wholeFrame = frame;
            wholeLeft = Cadence.budget(WHOLE_PER_FRAME);
        }
        if (wholeLeft <= 0) {
            return NONE;
        }
        wholeLeft--;
        return RECORD;
    }

    static void wholeReplay(E s) {
        replay(s);
    }

    static boolean wholeRecord(E s) {
        s.depth = MatrixMirror.net;
        if (!start(s, s.lookKey, planNow)) {
            return false;
        }
        return true;
    }

    private static boolean unbalancedLogged;

    static void wholeFinish(E s) {
        boolean keep = false;
        if (open && cur == s) {
            end();
            keep = s.list != 0 && MatrixMirror.net == s.depth;
            if (!keep && s.list != 0 && !unbalancedLogged) {
                unbalancedLogged = true;
                Apex.LOG.warn(
                        "tableau: a recording left the matrix stack at a different depth; that stand is drawn normally");
            }
        }
        if (keep) {
            return;
        }
        if (s.list != 0) {
            try {
                spare(s.list);
            } catch (Throwable ignored) {
            }
            s.list = 0;
        }
        s.born = 0L;
        if (s.blockedUntil < PlayerLod.frame() + 40) {
            s.blockedUntil = PlayerLod.frame() + 600;
        }
    }

    public static void endLayers() {
        judge();
        if (open && cur != null && !cur.whole) {
            end();
        }
    }

    public static void end() {
        if (!open) {
            return;
        }
        final E s = cur;
        open = false;
        cur = null;
        ModelBatch.hold--;
        StreamVbo.compileDepth--;
        try {
            GL11.glEndList();
            if (tmpPost == null || tmpPost.length != s.pre.length) {
                tmpPost = new long[s.pre.length];
            }
            GlMirror.snapshot(tmpPost);
            boolean colorSet = false;
            if (GlMirror.colorKnown()) {
                colorSet =
                        tmpPost[GlMirror.colorSlot(3)] != GlMirror.UNKNOWN
                                || tmpPost[GlMirror.colorSlot(0)] != GlMirror.UNKNOWN;
                if (!colorSet) {
                    for (int c = 0; c < 4; c++) {
                        final int k = GlMirror.colorSlot(c);
                        GlMirror.write(k, s.pre[k]);
                        tmpPost[k] = s.pre[k];
                    }
                }
            }
            s.colorSet = colorSet;
            int n = 0;
            for (int i = 0; i < tmpPost.length; i++) {
                if (tmpPost[i] != s.pre[i] || colorSet && GlMirror.isColor(i)) {
                    n++;
                }
            }
            s.di = new int[n];
            s.dv = new long[n];
            n = 0;
            for (int i = 0; i < tmpPost.length; i++) {
                if (tmpPost[i] != s.pre[i] || colorSet && GlMirror.isColor(i)) {
                    s.di[n] = i;
                    s.dv[n] = tmpPost[i];
                    n++;
                }
            }
            LegionState.snapshot(ltmp);
            int m = 0;
            for (int i = 0; i < ltmp.length; i++) {
                if (legionChanged(ltmp, s, i, colorSet)) {
                    m++;
                }
            }
            s.li = new int[m];
            s.lv = new long[m];
            m = 0;
            for (int i = 0; i < ltmp.length; i++) {
                if (legionChanged(ltmp, s, i, colorSet)) {
                    s.li[m] = i;
                    s.lv[m] = ltmp[i];
                    m++;
                }
            }
            s.col[0] = FontBatch.r;
            s.col[1] = FontBatch.g;
            s.col[2] = FontBatch.b;
            s.col[3] = FontBatch.a;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn(
                    "Still-player cache failed while closing a recording and is switched off", t);
            s.list = 0;
        }
    }

    private static boolean legionChanged(long[] now, E s, int i, boolean colorSet) {
        if (i >= 7 && i <= 10 && GlMirror.colorKnown()) {
            return colorSet;
        }
        return now[i] != s.lpre[i];
    }

    private static void colorBack(E s) {
        if (!GlMirror.colorKnown() || s.pre == null) {
            return;
        }
        try {
            if (GlMirror.get(GlMirror.colorSlot(3)) == GlMirror.UNKNOWN
                    || GlMirror.get(GlMirror.colorSlot(0)) == GlMirror.UNKNOWN) {
                for (int c = 0; c < 4; c++) {
                    final int k = GlMirror.colorSlot(c);
                    GlMirror.write(k, s.pre[k]);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void abort() {
        if (!open) {
            return;
        }
        final E s = cur;
        open = false;
        cur = null;
        ModelBatch.hold--;
        StreamVbo.compileDepth--;
        try {
            GL11.glEndList();
            spare(s.list);
        } catch (Throwable t) {
            failed = true;
        }
        colorBack(s);
        s.list = 0;
        s.blockedUntil = PlayerLod.frame() + (s.whole ? 40 : 240);
    }

    public static void frame(int frame) {
        if (open) {
            abort();
        }
        if ((frame & 255) != 0) {
            return;
        }
        for (int i = WHOLE.size() - 1; i >= 0; i--) {
            final E s = WHOLE.get(i);
            if (frame - s.lastUse > 600) {
                if (s.list != 0) {
                    GL11.glDeleteLists(s.list, 1);
                    s.list = 0;
                }
                s.listed = false;
                WHOLE.set(i, WHOLE.get(WHOLE.size() - 1));
                WHOLE.remove(WHOLE.size() - 1);
            }
        }
        if (MAP.isEmpty() && SHAPES.isEmpty()) {
            return;
        }
        purge(MAP, frame);
        purge(SHAPES, frame);
    }

    private static void purge(Map<?, E> m, int frame) {
        for (Iterator<E> it = m.values().iterator(); it.hasNext(); ) {
            final E s = it.next();
            if (frame - s.lastUse > 600) {
                if (s.list != 0) {
                    GL11.glDeleteLists(s.list, 1);
                }
                it.remove();
            }
        }
    }

    public static void reset() {
        if (open) {
            abort();
        }
        for (Map<?, E> m : java.util.List.<Map<?, E>>of(MAP, SHAPES)) {
            for (E s : m.values()) {
                if (s.list != 0) {
                    try {
                        GL11.glDeleteLists(s.list, 1);
                    } catch (Throwable ignored) {
                    }
                }
            }
            m.clear();
        }
        for (E s : WHOLE) {
            if (s.list != 0) {
                try {
                    GL11.glDeleteLists(s.list, 1);
                } catch (Throwable ignored) {
                }
                s.list = 0;
            }
            s.listed = false;
        }
        WHOLE.clear();
    }
}
