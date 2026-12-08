package dev.apex.misc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.entity.particle.Particle;

public final class ParticleFork {
    public interface Host {
        void apex$forkTick(Particle p);

        void apex$forkAdd(Particle p);
    }

    public interface Lit {
        void apex$prefillLight();
    }

    private static final int MIN_PER_PART = 192;
    private static final String PACKAGE = "net.minecraft.client.entity.particle.";
    private static final String[] SAFE = {
        "SmokeParticle",
        "LargeSmokeParticle",
        "FlameParticle",
        "CloudParticle",
        "CriticalHitParticle",
        "SpellParticle",
        "EmotionParticle",
        "NoteParticle",
        "PortalParticle",
        "EnchantingParticle",
        "RedstoneParticle",
        "ExplosionParticle",
        "LargeExplosionParticle",
        "WaterSplashParticle",
        "WaterBubbleParticle",
        "RainSplashParticle",
        "SuspendedParticle",
        "DepthSuspendParticle",
        "SnowShovelParticle",
        "ItemParticle",
        "BlockBreakingParticle",
        "BlockDustParticle",
        "FootstepParticle",
        "WakeParticle",
        "BarrierParticle"
    };

    private static final ConcurrentHashMap<Class<?>, Boolean> SAFE_CLASSES =
            new ConcurrentHashMap<Class<?>, Boolean>();
    private static final ThreadLocal<List<Particle>> CAPTURE = new ThreadLocal<List<Particle>>();
    private static volatile boolean capturing;
    private static Fork fork;
    private static boolean forkChecked;
    private static boolean failed;

    private ParticleFork() {}

    private static Fork fork() {
        if (!forkChecked) {
            forkChecked = true;
            int helpers =
                    Integer.getInteger(
                            "nyxel.forkHelpers",
                            Math.min(2, Runtime.getRuntime().availableProcessors() - 2));
            if (helpers >= 1) {
                fork = new Fork(helpers, "Nyxel-Fork");
            }
        }
        return fork;
    }

    static boolean safe(Class<?> c) {
        Boolean b = SAFE_CLASSES.get(c);
        if (b == null) {
            String n = c.getName();
            boolean ok = false;
            if (n.startsWith(PACKAGE)) {
                String simple = n.substring(PACKAGE.length());
                for (String s : SAFE) {
                    if (s.equals(simple)) {
                        ok = true;
                        break;
                    }
                }
            }
            b = ok;
            SAFE_CLASSES.put(c, b);
        }
        return b;
    }

    public static boolean capture(Particle p) {
        if (!capturing) {
            return false;
        }
        List<Particle> buf = CAPTURE.get();
        if (buf == null) {
            return false;
        }
        buf.add(p);
        return true;
    }

    public static boolean tick(final List<Particle> list, final Host host) {
        final Fork f = fork();
        if (f == null || failed) {
            return false;
        }
        final int n = list.size();
        if (f.partsFor(n, MIN_PER_PART) < 2) {
            return false;
        }
        @SuppressWarnings("unchecked")
        final List<Particle>[] buffers = new List[f.maxParts()];
        for (int i = 0; i < buffers.length; i++) {
            buffers[i] = new ArrayList<Particle>(0);
        }
        capturing = true;
        try {
            f.parallelFor(
                    n,
                    MIN_PER_PART,
                    new Fork.Part() {
                        @Override
                        public void run(int part, int from, int to) {
                            CAPTURE.set(buffers[part]);
                            try {
                                for (int i = from; i < to; i++) {
                                    Particle p = list.get(i);
                                    if (safe(p.getClass())) {
                                        host.apex$forkTick(p);
                                    }
                                }
                            } finally {
                                CAPTURE.remove();
                            }
                        }
                    });
        } catch (RuntimeException e) {
            failed = true;
            throw e;
        } finally {
            capturing = false;
        }
        for (int i = 0; i < n; i++) {
            Particle p = list.get(i);
            if (!safe(p.getClass())) {
                host.apex$forkTick(p);
            }
        }
        final java.util.IdentityHashMap<Particle, Boolean> fresh =
                new java.util.IdentityHashMap<Particle, Boolean>();
        for (List<Particle> b : buffers) {
            for (int i = 0; i < b.size(); i++) {
                fresh.put(b.get(i), Boolean.TRUE);
                host.apex$forkAdd(b.get(i));
            }
        }
        if (!fresh.isEmpty()) {
            for (int i = Math.max(0, list.size() - fresh.size()); i < list.size(); i++) {
                Particle p = list.get(i);
                if (fresh.containsKey(p)) {
                    host.apex$forkTick(p);
                }
            }
        }
        try {
            f.parallelFor(
                    list.size(),
                    MIN_PER_PART,
                    new Fork.Part() {
                        @Override
                        public void run(int part, int from, int to) {
                            for (int i = from; i < to; i++) {
                                Particle p = list.get(i);
                                if (!p.removed && safe(p.getClass())) {
                                    ((Lit) (Object) p).apex$prefillLight();
                                }
                            }
                        }
                    });
        } catch (RuntimeException e) {
            failed = true;
            throw e;
        }
        return true;
    }
}
