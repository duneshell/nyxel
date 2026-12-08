package dev.apex.misc;

import java.io.File;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

public final class ThreadNice {
    private ThreadNice() {}

    private static final int PRIO_PROCESS = 0;
    private static boolean started;
    private static MethodHandle setpriority;

    public static void start() {
        if (started
                || !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
            return;
        }
        started = true;
        final Thread t = new Thread(ThreadNice::run, "Nyxel-Nice");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static int niceFor(String comm) {
        if (comm.startsWith("FastProf-TraceW")
                || comm.startsWith("FastProf-JfrSum")
                || comm.startsWith("JFR ")
                || comm.startsWith("Nyxel-JitWarm")
                || comm.startsWith("Nyxel-JoinProb")
                || comm.startsWith("Nyxel-Nice")
                || comm.startsWith("Apex-CompactRep")) {
            return 19;
        }
        if (comm.startsWith("Apex-ClassPrelo")
                || comm.startsWith("OneConfig Class")
                || comm.startsWith("Apex-Predecode")
                || comm.startsWith("Apex-Warmup")
                || comm.startsWith("DefaultDispatcher")) {
            return 15;
        }
        if (comm.startsWith("Nyxel-Voxel")) {
            return 12;
        }
        return -1;
    }

    private static boolean init() {
        try {
            final Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
            final Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            final Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
            final Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            final Class<?> descC = Class.forName("java.lang.foreign.FunctionDescriptor");
            final Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
            final Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");
            final Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            final Object lookup = linkerC.getMethod("defaultLookup").invoke(linker);
            final java.util.Optional<?> sym =
                    (java.util.Optional<?>)
                            lookupC.getMethod("find", String.class).invoke(lookup, "setpriority");
            if (!sym.isPresent()) {
                return false;
            }
            final Object jInt = valueC.getField("JAVA_INT").get(null);
            final Object layouts = java.lang.reflect.Array.newInstance(layoutC, 3);
            for (int i = 0; i < 3; i++) {
                java.lang.reflect.Array.set(layouts, i, jInt);
            }
            final Object desc =
                    descC.getMethod("of", layoutC, layouts.getClass()).invoke(null, jInt, layouts);
            final Object noOpts = java.lang.reflect.Array.newInstance(optC, 0);
            setpriority =
                    (MethodHandle)
                            linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass())
                                    .invoke(linker, sym.get(), desc, noOpts);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void run() {
        if (!init()) {
            return;
        }
        final java.util.Map<String, Integer> done = new java.util.HashMap<>();
        final long t0 = System.nanoTime();
        try {
            while (true) {
                scan(done);
                Thread.sleep(System.nanoTime() - t0 < 180_000_000_000L ? 100L : 1000L);
            }
        } catch (Throwable t) {
        }
    }

    private static void scan(java.util.Map<String, Integer> done) throws Throwable {
        final File[] tasks = new File("/proc/self/task").listFiles();
        if (tasks == null) {
            return;
        }
        for (File d : tasks) {
            final String tid = d.getName();
            final Integer seen = done.get(tid);
            if (seen != null && (seen < 0 || seen >= 8)) {
                continue;
            }
            final String comm;
            try {
                comm =
                        new String(
                                        Files.readAllBytes(new File(d, "comm").toPath()),
                                        StandardCharsets.UTF_8)
                                .trim();
            } catch (Throwable gone) {
                continue;
            }
            final int nice = niceFor(comm);
            if (nice < 0) {
                done.put(tid, seen == null ? 1 : seen + 1);
                continue;
            }
            setpriority.invokeWithArguments(PRIO_PROCESS, Integer.parseInt(tid), nice);
            done.put(tid, -1);
        }
    }
}
