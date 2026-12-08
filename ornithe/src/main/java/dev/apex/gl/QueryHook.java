package dev.apex.gl;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class QueryHook {
    private QueryHook() {}

    private static final String SELF = "dev/apex/gl/QueryHook";
    private static final int TIMESTAMP = 0x8E28;
    private static final byte[]
            MARK1 = "glGetQueryObject".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1),
            MARK2 = "glQueryCounter".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    private static volatile boolean said;
    private static final java.util.concurrent.atomic.AtomicInteger SEEN =
            new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.ConcurrentLinkedQueue<String> NOTES =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static void note(String s) {
        NOTES.add(s);
    }

    private static String hookFor(String owner, String name, String desc) {
        if (!owner.startsWith("org/lwjgl/opengl/")) {
            return null;
        }
        if (name.equals("glQueryCounter") && desc.equals("(II)V")) {
            return "counter";
        }
        if (name.startsWith("nglGetQueryObject") && desc.equals("(IIJ)V")) {
            return name.contains("64") ? "nGet64" : "nGet32";
        }
        if (!name.startsWith("glGetQueryObject")) {
            return null;
        }
        switch (desc) {
            case "(II)I":
                return "get32";
            case "(II)J":
                return "get64";
            case "(IILjava/nio/IntBuffer;)V":
                return "getIb";
            case "(IILjava/nio/LongBuffer;)V":
                return "getLb";
            case "(II[I)V":
                return "getIa";
            case "(II[J)V":
                return "getLa";
            default:
                return null;
        }
    }

    private static final String
            FIND_STATIC =
                    "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;",
            UNREFLECT = "(Ljava/lang/reflect/Method;)Ljava/lang/invoke/MethodHandle;";

    private static MethodHandle hookHandle(Class<?> c, String name, MethodType type) {
        if (c == null || name == null || type == null) {
            return null;
        }
        final String owner = c.getName().replace('.', '/');
        final String h = hookFor(owner, name, type.toMethodDescriptorString());
        if (h == null) {
            return null;
        }
        try {
            final MethodHandle m =
                    MethodHandles.publicLookup().findStatic(QueryHook.class, h, type);
            if (!saidHandle) {
                saidHandle = true;
                note(
                        "GPU query reads: a method handle to "
                                + c.getSimpleName()
                                + "."
                                + name
                                + " is answered by Nyxel's hook (mapped buffer, no GL-thread wait)");
            }
            return m;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static volatile boolean saidHandle;

    public static java.lang.reflect.Method getMethod(Class<?> c, String name, Class<?>... types)
            throws NoSuchMethodException {
        return reflected(c, c.getMethod(name, types), types);
    }

    public static java.lang.reflect.Method getDeclaredMethod(
            Class<?> c, String name, Class<?>... types) throws NoSuchMethodException {
        return reflected(c, c.getDeclaredMethod(name, types), types);
    }

    private static java.lang.reflect.Method reflected(
            Class<?> c, java.lang.reflect.Method real, Class<?>[] types) {
        try {
            if (c.getName().startsWith("org.lwjgl.opengl.")
                    && java.lang.reflect.Modifier.isStatic(real.getModifiers())) {
                final String h =
                        hookFor(
                                c.getName().replace('.', '/'),
                                real.getName(),
                                MethodType.methodType(
                                                real.getReturnType(), real.getParameterTypes())
                                        .toMethodDescriptorString());
                if (h != null) {
                    final java.lang.reflect.Method m =
                            QueryHook.class.getMethod(h, real.getParameterTypes());
                    if (!saidReflect) {
                        saidReflect = true;
                        note(
                                "GPU query reads: reflection on "
                                        + c.getSimpleName()
                                        + "."
                                        + real.getName()
                                        + " is answered by Nyxel's hook (mapped buffer, no GL-thread wait)");
                    }
                    return m;
                }
            }
        } catch (Throwable t) {
        }
        return real;
    }

    private static volatile boolean saidReflect;

    public static MethodHandle findStatic(
            MethodHandles.Lookup l, Class<?> c, String name, MethodType type)
            throws ReflectiveOperationException {
        final MethodHandle h = hookHandle(c, name, type);
        return h != null ? h : l.findStatic(c, name, type);
    }

    public static MethodHandle unreflect(MethodHandles.Lookup l, java.lang.reflect.Method m)
            throws IllegalAccessException {
        if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
            final MethodHandle h =
                    hookHandle(
                            m.getDeclaringClass(),
                            m.getName(),
                            MethodType.methodType(m.getReturnType(), m.getParameterTypes()));
            if (h != null) {
                return h;
            }
        }
        return l.unreflect(m);
    }

    public static byte[] rewrite(String name, byte[] bytes) {
        if (bytes == null
                || name == null
                || name.startsWith("dev.apex.")
                || name.startsWith("org.lwjgl.")
                || name.startsWith("pl.tomgirl.pylon")
                || !contains(bytes, MARK1) && !contains(bytes, MARK2)) {
            return bytes;
        }
        SEEN.incrementAndGet();
        final ClassReader reader = new ClassReader(bytes);
        final boolean[] changed = new boolean[1];
        final int[] seenCalls = new int[1];
        final StringBuilder[] seenText = new StringBuilder[1];
        final ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String n, String d, String sig, String[] ex) {
                        return new MethodVisitor(
                                Opcodes.ASM9, super.visitMethod(access, n, d, sig, ex)) {
                            private org.objectweb.asm.Handle hooked(org.objectweb.asm.Handle h) {
                                if (h.getTag() == Opcodes.H_INVOKESTATIC && !h.isInterface()) {
                                    final String hk =
                                            hookFor(h.getOwner(), h.getName(), h.getDesc());
                                    if (hk != null) {
                                        changed[0] = true;
                                        return new org.objectweb.asm.Handle(
                                                Opcodes.H_INVOKESTATIC,
                                                SELF,
                                                hk,
                                                h.getDesc(),
                                                false);
                                    }
                                }
                                return h;
                            }

                            @Override
                            public void visitInvokeDynamicInsn(
                                    String dn,
                                    String dd,
                                    org.objectweb.asm.Handle bsm,
                                    Object... args) {
                                Object[] out = args;
                                for (int i = 0; i < args.length; i++) {
                                    if (args[i] instanceof org.objectweb.asm.Handle) {
                                        final org.objectweb.asm.Handle nh =
                                                hooked((org.objectweb.asm.Handle) args[i]);
                                        if (nh != args[i]) {
                                            if (out == args) {
                                                out = args.clone();
                                            }
                                            out[i] = nh;
                                        }
                                    }
                                }
                                super.visitInvokeDynamicInsn(dn, dd, bsm, out);
                            }

                            @Override
                            public void visitLdcInsn(Object value) {
                                super.visitLdcInsn(
                                        value instanceof org.objectweb.asm.Handle
                                                ? hooked((org.objectweb.asm.Handle) value)
                                                : value);
                            }

                            @Override
                            public void visitMethodInsn(
                                    int op, String owner, String mn, String md, boolean itf) {
                                if (op == Opcodes.INVOKEVIRTUAL
                                        && owner.equals("java/lang/Class")
                                        && !itf
                                        && (mn.equals("getMethod")
                                                || mn.equals("getDeclaredMethod"))
                                        && md.equals(
                                                "(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;")) {
                                    changed[0] = true;
                                    super.visitMethodInsn(
                                            Opcodes.INVOKESTATIC,
                                            SELF,
                                            mn,
                                            "(Ljava/lang/Class;" + md.substring(1),
                                            false);
                                    return;
                                }
                                if (op == Opcodes.INVOKEVIRTUAL
                                        && owner.equals("java/lang/invoke/MethodHandles$Lookup")
                                        && !itf) {
                                    if (mn.equals("findStatic") && md.equals(FIND_STATIC)) {
                                        changed[0] = true;
                                        super.visitMethodInsn(
                                                Opcodes.INVOKESTATIC,
                                                SELF,
                                                "findStatic",
                                                "(Ljava/lang/invoke/MethodHandles$Lookup;"
                                                        + md.substring(1),
                                                false);
                                        return;
                                    }
                                    if (mn.equals("unreflect") && md.equals(UNREFLECT)) {
                                        changed[0] = true;
                                        super.visitMethodInsn(
                                                Opcodes.INVOKESTATIC,
                                                SELF,
                                                "unreflect",
                                                "(Ljava/lang/invoke/MethodHandles$Lookup;"
                                                        + md.substring(1),
                                                false);
                                        return;
                                    }
                                }
                                if (op == Opcodes.INVOKESTATIC && !itf) {
                                    final String h = hookFor(owner, mn, md);
                                    if (h != null) {
                                        changed[0] = true;
                                        super.visitMethodInsn(op, SELF, h, md, false);
                                        return;
                                    }
                                }
                                if (seenCalls[0] < 4
                                        && (mn.contains("QueryObject")
                                                || mn.contains("QueryCounter"))) {
                                    seenCalls[0]++;
                                    if (seenText[0] == null) {
                                        seenText[0] = new StringBuilder();
                                    }
                                    seenText[0]
                                            .append(' ')
                                            .append(op)
                                            .append(':')
                                            .append(owner)
                                            .append('.')
                                            .append(mn)
                                            .append(md);
                                }
                                super.visitMethodInsn(op, owner, mn, md, itf);
                            }
                        };
                    }
                },
                0);
        if (!changed[0]) {
            if (seenText[0] != null) {
                note(
                        "GPU query reads: "
                                + reader.getClassName()
                                + " names query functions, none rewritten; instructions (opcode:owner.name desc):"
                                + seenText[0]);
            } else if (SEEN.get() <= 4) {
                note(
                        "GPU query reads: "
                                + reader.getClassName()
                                + " names query functions only as text (reflection, a string or a call this does not know)");
            }
            return bytes;
        }
        if (!said) {
            said = true;
            note(
                    "GPU query reads: "
                            + reader.getClassName()
                            + " reads GPU timestamps; its reads are answered from a mapped buffer where they can be (no GL-thread wait)");
        }
        return writer.toByteArray();
    }

    private static boolean contains(byte[] hay, byte[] mark) {
        outer:
        for (int i = 0, n = hay.length - mark.length; i <= n; i++) {
            if (hay[i] != mark[0]) {
                continue;
            }
            for (int j = 1; j < mark.length; j++) {
                if (hay[i + j] != mark[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static final class Real {
        static final MethodHandle COUNTER, GET_I, GET_L, GET_IB, GET_LB, PUT_I, PUT_L;

        static {
            MethodHandle c = null,
                    gi = null,
                    gl = null,
                    gib = null,
                    glb = null,
                    pi = null,
                    pl = null;
            final MethodHandles.Lookup l = MethodHandles.publicLookup();
            final Class<?> I = int.class, V = void.class, J = long.class;
            try {
                final Class<?> g33 = Class.forName("org.lwjgl.opengl.GL33C"),
                        g15 = Class.forName("org.lwjgl.opengl.GL15C");
                c = l.findStatic(g33, "glQueryCounter", MethodType.methodType(V, I, I));
                gi = l.findStatic(g15, "glGetQueryObjecti", MethodType.methodType(I, I, I));
                gl = l.findStatic(g33, "glGetQueryObjecti64", MethodType.methodType(J, I, I));
                gib =
                        l.findStatic(
                                g15,
                                "glGetQueryObjectiv",
                                MethodType.methodType(V, I, I, IntBuffer.class));
                glb =
                        l.findStatic(
                                g33,
                                "glGetQueryObjecti64v",
                                MethodType.methodType(V, I, I, LongBuffer.class));
                final Class<?> mu = Class.forName("org.lwjgl.system.MemoryUtil");
                pi = l.findStatic(mu, "memPutInt", MethodType.methodType(V, J, I));
                pl = l.findStatic(mu, "memPutLong", MethodType.methodType(V, J, J));
            } catch (Throwable t) {
                java.util.logging.Logger.getLogger("nyxel")
                        .warning("GPU query reads: core functions not found (" + t + ")");
            }
            COUNTER = c;
            GET_I = gi;
            GET_L = gl;
            GET_IB = gib;
            GET_LB = glb;
            PUT_I = pi;
            PUT_L = pl;
        }
    }

    private static Thread owner;
    public static long answered, passed;

    private static boolean mine() {
        final Thread t = Thread.currentThread();
        if (owner == null) {
            owner = t;
        }
        return owner == t;
    }

    private static long mirror(int id, int pname) {
        if (!mine()) {
            return Long.MIN_VALUE;
        }
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        if (v != Long.MIN_VALUE) {
            answered++;
        } else {
            passed++;
        }
        return v;
    }

    public static void counter(int id, int target) throws Throwable {
        Real.COUNTER.invokeExact(id, target);
        if (target == TIMESTAMP && mine()) {
            dev.apex.misc.QueryMirror.counted(id);
        }
    }

    public static int get32(int id, int pname) throws Throwable {
        final long v = mirror(id, pname);
        return v != Long.MIN_VALUE ? (int) v : (int) Real.GET_I.invokeExact(id, pname);
    }

    public static long get64(int id, int pname) throws Throwable {
        final long v = mirror(id, pname);
        return v != Long.MIN_VALUE ? v : (long) Real.GET_L.invokeExact(id, pname);
    }

    public static void getIb(int id, int pname, IntBuffer out) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            out.put(out.position(), (int) v);
        } else {
            Real.GET_IB.invokeExact(id, pname, out);
        }
    }

    public static void getLb(int id, int pname, LongBuffer out) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            out.put(out.position(), v);
        } else {
            Real.GET_LB.invokeExact(id, pname, out);
        }
    }

    public static void getIa(int id, int pname, int[] out) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            out[0] = (int) v;
        } else {
            out[0] = (int) Real.GET_I.invokeExact(id, pname);
        }
    }

    public static void getLa(int id, int pname, long[] out) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            out[0] = v;
        } else {
            out[0] = (long) Real.GET_L.invokeExact(id, pname);
        }
    }

    public static void nGet32(int id, int pname, long address) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            Real.PUT_I.invokeExact(address, (int) v);
        } else {
            Real.PUT_I.invokeExact(address, (int) Real.GET_I.invokeExact(id, pname));
        }
    }

    public static void nGet64(int id, int pname, long address) throws Throwable {
        final long v = mirror(id, pname);
        if (v != Long.MIN_VALUE) {
            Real.PUT_L.invokeExact(address, v);
        } else {
            Real.PUT_L.invokeExact(address, (long) Real.GET_L.invokeExact(id, pname));
        }
    }

    private static long reportAt = System.nanoTime();

    public static void frameEnd() {
        for (String m; (m = NOTES.poll()) != null; ) {}
        final long now = System.nanoTime();
        if (now - reportAt < 10_000_000_000L) {
            return;
        }
        reportAt = now;
        answered = 0;
        passed = 0;
    }
}
