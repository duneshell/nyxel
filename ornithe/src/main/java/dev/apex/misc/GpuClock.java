package dev.apex.misc;

import dev.apex.Apex;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.locks.LockSupport;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL43C;

public final class GpuClock {
    private GpuClock() {}

    private static volatile boolean stop;
    private static volatile Thread thread;

    private static final String CS =
            "#version 430\nlayout(local_size_x=64) in;\nlayout(std430,binding=0) buffer B { float o[]; };\nuniform int n;\n"
                    + "void main(){ float a=float(gl_GlobalInvocationID.x)*0.001; for(int i=0;i<n;i++){ a=fract(a*1.0001+0.37); }\n"
                    + "o[gl_GlobalInvocationID.x]=a; }\n";
    private static final int GROUPS = 2048;

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    public static void start(Runnable[] ctx) {
        if (ctx == null || thread != null) {
            return;
        }
        final Path dev = card();
        if (dev == null) {
            return;
        }
        stop = false;
        final Thread t = new Thread(() -> run(ctx, dev), "Nyxel-GpuClock");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        thread = t;
        t.start();
    }

    public static void stop() {
        stop = true;
        final Thread t = thread;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        thread = null;
    }

    private static Path card() {
        try (var s = Files.list(Path.of("/sys/class/drm"))) {
            Path best = null;
            long bestMem = -1;
            for (final Path p : (Iterable<Path>) s::iterator) {
                final String n = p.getFileName().toString();
                if (!n.matches("card\\d+")) {
                    continue;
                }
                final Path d = p.resolve("device");
                try {
                    if (!Files.readString(d.resolve("vendor")).trim().equals("0x1002")
                            || !Files.isReadable(d.resolve("gpu_busy_percent"))) {
                        continue;
                    }
                    Long.parseLong(Files.readString(d.resolve("gpu_busy_percent")).trim());
                    long mem = 0;
                    try {
                        mem =
                                Long.parseLong(
                                        Files.readString(d.resolve("mem_info_vram_total")).trim());
                    } catch (Exception ignored) {
                    }
                    if (mem > bestMem) {
                        bestMem = mem;
                        best = d;
                    }
                } catch (Exception ignored) {
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    private static int busy(Path d) {
        try {
            return Integer.parseInt(Files.readString(d.resolve("gpu_busy_percent")).trim());
        } catch (Exception e) {
            return -1;
        }
    }

    private static double clockShare(Path d) {
        try {
            int cur = -1, max = 0;
            for (final String line : Files.readAllLines(d.resolve("pp_dpm_sclk"))) {
                final int c = line.indexOf(':');
                final int m = line.toLowerCase(java.util.Locale.ROOT).indexOf("mhz");
                if (c < 0 || m < 0) {
                    continue;
                }
                final int v = Integer.parseInt(line.substring(c + 1, m).trim());
                max = Math.max(max, v);
                if (line.contains("*")) {
                    cur = v;
                }
            }
            return cur > 0 && max > 0 ? (double) cur / max : -1.0;
        } catch (Exception e) {
            return -1.0;
        }
    }

    private static void run(Runnable[] ctx, Path d) {
        boolean bound = false;
        try {
            ctx[0].run();
            bound = true;
            final int sh = (int) h("GL20C", "glCreateShader", int.class, int.class).invoke(0x91B9);
            h("GL20C", "glShaderSource", void.class, int.class, CharSequence.class).invoke(sh, CS);
            h("GL20C", "glCompileShader", void.class, int.class).invoke(sh);
            if ((int) h("GL20C", "glGetShaderi", int.class, int.class, int.class).invoke(sh, 0x8B81)
                    == 0) {
                Apex.LOG.warn(
                        "GpuClock: shader failed: {}",
                        (String)
                                h("GL20C", "glGetShaderInfoLog", String.class, int.class)
                                        .invoke(sh));
                return;
            }
            final int prog = (int) h("GL20C", "glCreateProgram", int.class).invoke();
            h("GL20C", "glAttachShader", void.class, int.class, int.class).invoke(prog, sh);
            h("GL20C", "glLinkProgram", void.class, int.class).invoke(prog);
            if ((int)
                            h("GL20C", "glGetProgrami", int.class, int.class, int.class)
                                    .invoke(prog, 0x8B82)
                    == 0) {
                Apex.LOG.warn("GpuClock: program failed");
                return;
            }
            final int buf = (int) h("GL45C", "glCreateBuffers", int.class).invoke();
            h("GL45C", "glNamedBufferStorage", void.class, int.class, long.class, int.class)
                    .invoke(buf, (long) GROUPS * 64 * 4, 0);
            final int loc =
                    (int)
                            h(
                                            "GL20C",
                                            "glGetUniformLocation",
                                            int.class,
                                            int.class,
                                            CharSequence.class)
                                    .invoke(prog, "n");
            GL20C.glUseProgram(prog);
            GL30C.glBindBufferBase(0x90D2, 0, buf);

            int iters = 2000;
            double duty = 1.0;
            long nextPoll = 0;
            boolean boost = true;
            long boostEnd = System.nanoTime() + 8_000_000_000L, coolUntil = 0L;
            while (!stop) {
                final long now = System.nanoTime();
                if (now >= nextPoll) {
                    nextPoll = now + 100_000_000L;
                    final int b = busy(d);
                    if (b >= 0) {
                        final double cs = clockShare(d);
                        if (cs >= 0 && cs < 0.8 && (now >= coolUntil || cs < 0.5)) {
                            if (!boost) {
                                boostEnd = now + 1_500_000_000L;
                            }
                            boost = true;
                        }
                        if (boost && (cs >= 0.9 || now >= boostEnd)) {
                            boost = false;
                            coolUntil = now + 4_000_000_000L;
                        }
                        final int target = boost ? 95 : 30;
                        duty =
                                b < target
                                        ? Math.min(1.0, duty + 0.05 + (target - b) / 400.0)
                                        : Math.max(0.0, duty - 0.03);
                    }
                }
                if (duty < 0.02) {
                    LockSupport.parkNanos(20_000_000L);
                    continue;
                }
                GL20C.glUniform1i(loc, iters);
                final long t0 = System.nanoTime();
                GL43C.glDispatchCompute(GROUPS, 1, 1);
                GL11C.glFinish();
                final long took = System.nanoTime() - t0;
                final double ratio = 100_000.0 / Math.max(20_000L, took);
                iters =
                        (int)
                                Math.max(
                                        8,
                                        Math.min(
                                                2_000_000,
                                                iters * Math.max(0.5, Math.min(2.0, ratio))));
                if (duty < 1.0) {
                    LockSupport.parkNanos((long) (took * (1.0 - duty) / duty));
                }
            }
        } catch (Throwable e) {
            Apex.LOG.warn("GpuClock: stopped ({})", e.toString());
        } finally {
            if (bound) {
                try {
                    ctx[1].run();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
