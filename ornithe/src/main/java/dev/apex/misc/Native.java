package dev.apex.misc;

import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Native {
    private Native() {}

    static final String OS = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
    static final boolean WINDOWS = OS.contains("win"),
            MAC = OS.contains("mac") || OS.contains("darwin"),
            LINUX = OS.contains("linux");
    private static boolean init, ok;
    private static Class<?> linkerC, lookupC, segC, layoutC, descC, optC, arenaC, allocC;
    private static Object linker, defaultLookup, arena, noOpts;
    static Object INT, LONG, ADDRESS, NULL;
    private static java.lang.reflect.Method of, ofVoid, down, libLookup, find;

    static {
        ok();
    }

    static synchronized boolean ok() {
        if (init) {
            return ok;
        }
        init = true;
        try {
            linkerC = Class.forName("java.lang.foreign.Linker");
            lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            segC = Class.forName("java.lang.foreign.MemorySegment");
            layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            descC = Class.forName("java.lang.foreign.FunctionDescriptor");
            final Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
            optC = Class.forName("java.lang.foreign.Linker$Option");
            arenaC = Class.forName("java.lang.foreign.Arena");
            allocC = Class.forName("java.lang.foreign.SegmentAllocator");
            linker = linkerC.getMethod("nativeLinker").invoke(null);
            defaultLookup = linkerC.getMethod("defaultLookup").invoke(linker);
            arena = arenaC.getMethod("global").invoke(null);
            INT = valueC.getField("JAVA_INT").get(null);
            LONG = valueC.getField("JAVA_LONG").get(null);
            ADDRESS = valueC.getField("ADDRESS").get(null);
            NULL = segC.getField("NULL").get(null);
            noOpts = java.lang.reflect.Array.newInstance(optC, 0);
            final Class<?> layouts = java.lang.reflect.Array.newInstance(layoutC, 0).getClass();
            of = descC.getMethod("of", layoutC, layouts);
            ofVoid = descC.getMethod("ofVoid", layouts);
            down = linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass());
            libLookup = lookupC.getMethod("libraryLookup", String.class, arenaC);
            find = lookupC.getMethod("find", String.class);
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        return ok;
    }

    static MethodHandle fn(String lib, String name, Object ret, Object... args) {
        if (!ok()) {
            return null;
        }
        try {
            final Object lookup = lib == null ? defaultLookup : libLookup.invoke(null, lib, arena);
            final java.util.Optional<?> sym = (java.util.Optional<?>) find.invoke(lookup, name);
            if (!sym.isPresent()) {
                return null;
            }
            final Object desc = descriptor(ret, args);
            return (MethodHandle) down.invoke(linker, sym.get(), desc, noOpts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object descriptor(Object ret, Object[] args) throws Throwable {
        final Object arr = java.lang.reflect.Array.newInstance(layoutC, args.length);
        for (int i = 0; i < args.length; i++) {
            java.lang.reflect.Array.set(arr, i, args[i]);
        }
        return ret == null ? ofVoid.invoke(null, arr) : of.invoke(null, ret, arr);
    }

    private static void segInit() throws Throwable {
        if (ofAddress == null) {
            ofAddress = segC.getMethod("ofAddress", long.class);
            reinterpret = segC.getMethod("reinterpret", long.class);
        }
    }

    static long sym(String lib, String name) {
        if (!ok()) {
            return 0L;
        }
        try {
            final Object lookup = lib == null ? defaultLookup : libLookup.invoke(null, lib, arena);
            final java.util.Optional<?> s = (java.util.Optional<?>) find.invoke(lookup, name);
            return s.isPresent() ? address(s.get()) : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    static MethodHandle fnAt(long addr, Object ret, Object... args) {
        if (!ok() || addr == 0L) {
            return null;
        }
        try {
            segInit();
            final Object seg = ofAddress.invoke(null, addr);
            final Object desc = descriptor(ret, args);
            return (MethodHandle) down.invoke(linker, seg, desc, noOpts);
        } catch (Throwable t) {
            return null;
        }
    }

    static Object alloc(long bytes) {
        try {
            return allocC.getMethod("allocate", long.class).invoke(arena, bytes);
        } catch (Throwable t) {
            return null;
        }
    }

    static Object cString(String s) {
        try {
            return allocC.getMethod("allocateFrom", String.class).invoke(arena, s);
        } catch (Throwable t) {
            try {
                return allocC.getMethod("allocateUtf8String", String.class).invoke(arena, s);
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    private static java.lang.reflect.Method ofAddress, reinterpret, address;

    static ByteBuffer at(long addr, long bytes) {
        try {
            segInit();
            return buffer(reinterpret.invoke(ofAddress.invoke(null, addr), bytes));
        } catch (Throwable t) {
            return null;
        }
    }

    static long address(Object seg) {
        try {
            if (address == null) {
                address = segC.getMethod("address");
            }
            return (Long) address.invoke(seg);
        } catch (Throwable t) {
            return 0L;
        }
    }

    static ByteBuffer buffer(Object seg) {
        try {
            return ((ByteBuffer) segC.getMethod("asByteBuffer").invoke(seg))
                    .order(ByteOrder.nativeOrder());
        } catch (Throwable t) {
            return null;
        }
    }
}
