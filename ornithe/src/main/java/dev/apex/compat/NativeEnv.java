package dev.apex.compat;

/**
 * Sets or removes a process environment variable through libc {@code putenv} (Java's {@code
 * System.getenv} is read-only). Thread: pre-launch.
 */
public final class NativeEnv {
    private NativeEnv() {}

    /**
     * {@code NAME=value} sets, plain {@code NAME} removes. Returns a description of how it was
     * done, or null when libc was not reachable.
     */
    public static String put(String kv) {
        try {
            final Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
            final Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            final Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
            final Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            final Class<?> descC = Class.forName("java.lang.foreign.FunctionDescriptor");
            final Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
            final Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");
            final Class<?> arenaC = Class.forName("java.lang.foreign.Arena");

            final Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            final Object lookup = linkerC.getMethod("defaultLookup").invoke(linker);
            final java.util.Optional<?> sym =
                    (java.util.Optional<?>)
                            lookupC.getMethod("find", String.class).invoke(lookup, "putenv");
            if (!sym.isPresent()) {
                return null;
            }
            final Object jInt = valueC.getField("JAVA_INT").get(null);
            final Object addr = valueC.getField("ADDRESS").get(null);
            final Object layouts = java.lang.reflect.Array.newInstance(layoutC, 1);
            java.lang.reflect.Array.set(layouts, 0, addr);
            final Object desc =
                    descC.getMethod("of", layoutC, layouts.getClass()).invoke(null, jInt, layouts);
            final Object noOpts = java.lang.reflect.Array.newInstance(optC, 0);
            final java.lang.invoke.MethodHandle h =
                    (java.lang.invoke.MethodHandle)
                            linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass())
                                    .invoke(linker, sym.get(), desc, noOpts);

            final Class<?> allocC = Class.forName("java.lang.foreign.SegmentAllocator");
            final Object arena = arenaC.getMethod("global").invoke(null);
            Object str;
            try {
                str = allocC.getMethod("allocateFrom", String.class).invoke(arena, kv);
            } catch (NoSuchMethodException old) {
                str = allocC.getMethod("allocateUtf8String", String.class).invoke(arena, kv);
            }
            final int r = (Integer) h.invokeWithArguments(str);
            return r == 0 ? "Java foreign function API" : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
