package dev.apex.terrain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public final class Gpu {
    private Gpu() {}

    public static final int ARRAY = 34962,
            TEXTURE_BUFFER = 35882,
            SSBO = 37074,
            INDIRECT = 36671,
            STATIC = 35044,
            DYNAMIC = 35048;

    /**
     * A vertex array whose attribute 0 is enabled on a small buffer (divisor at its maximum, so it
     * always reads element 0). Draws that build their vertices from gl_VertexID still need
     * attribute 0 enabled on compatibility-profile drivers (P0.8). The buffer stays attached.
     */
    public static int emptyVao() {
        final int prevVao = GL11.glGetInteger(34229), prevBuf = GL11.glGetInteger(34964);
        final int vao = org.lwjgl.opengl.GL30.glGenVertexArrays();
        org.lwjgl.opengl.GL30.glBindVertexArray(vao);
        final int buf = org.lwjgl.opengl.GL15.glGenBuffers();
        org.lwjgl.opengl.GL15.glBindBuffer(ARRAY, buf);
        org.lwjgl.opengl.GL15.glBufferData(ARRAY, 16L, STATIC);
        GL20.glVertexAttribPointer(0, 1, GL11.GL_FLOAT, false, 0, 0L);
        org.lwjgl.opengl.GL33.glVertexAttribDivisor(0, Integer.MAX_VALUE);
        GL20.glEnableVertexAttribArray(0);
        org.lwjgl.opengl.GL15.glBindBuffer(ARRAY, prevBuf);
        org.lwjgl.opengl.GL30.glBindVertexArray(prevVao);
        return vao;
    }

    public static ByteBuffer bytes(int n) {
        return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
    }

    public static IntBuffer ints(int n) {
        return bytes(n * 4).asIntBuffer();
    }

    public static FloatBuffer floats(int n) {
        return bytes(n * 4).asFloatBuffer();
    }

    private static final java.util.HashMap<String, Integer> PRE = new java.util.HashMap<>();
    private static int preAt;
    private static final java.util.HashMap<String, Integer> NAMED = new java.util.HashMap<>();

    public static boolean prelinked() {
        return preAt >= 99;
    }

    public static int prelinked(String name) {
        final Integer p = NAMED.get(name);
        return p == null ? 0 : p;
    }

    private static String key(String name, String v, String f, String c) {
        return name
                + '|'
                + (v == null ? 0 : v.hashCode())
                + '|'
                + (f == null ? 0 : f.hashCode())
                + '|'
                + (c == null ? 0 : c.hashCode());
    }

    private static void pre(String name, String v, String f, String c) {
        try {
            final int p = link(name, v, f, c);
            NAMED.put(name, p);
            PRE.put(key(name, v, f, c), p);
        } catch (Throwable ignored) {
        }
    }

    public static void prelinkStep() {
        final boolean gl43 = org.lwjgl.opengl.GLContext.getCapabilities().OpenGL43;
        switch (preAt++) {
            case 0:
                pre("terrain", Shaders.VERTEX, Shaders.FRAGMENT, null);
                break;
            case 1:
                pre("terrain-solid", Shaders.VERTEX, Shaders.FRAGMENT_SOLID, null);
                break;
            case 2:
            case 3:
            case 4:
                break;
            case 5:
                if (gl43) {
                    pre("terrain cull", null, null, Shaders.cull(true, true));
                }
                break;
            case 6:
                if (gl43) {
                    pre("terrain cull", null, null, Shaders.cull(false, true));
                }
                break;
            case 7:
                if (gl43) {
                    pre("terrain cull", null, null, Shaders.cull(true, false));
                }
                break;
            case 8:
                if (gl43) {
                    pre("terrain cull", null, null, Shaders.cull(false, false));
                }
                break;
            case 9:
                if (gl43) {
                    pre("terrain hiz", null, null, Shaders.REDUCE);
                }
                break;
            case 10:
                if (gl43) {
                    pre("terrain translucent sort", null, null, Shaders.TSORT);
                }
                break;
            case 11:
                if (gl43) {
                    pre("terrain occlusion test", Shaders.OCC_VERTEX, Shaders.OCC_FRAGMENT, null);
                }
                break;
            case 12:
                if (gl43) {
                    pre("buffer copy", null, null, Shaders.ARENA_COPY);
                }
                break;
            case 13:
                if (gl43) {
                    pre("gpu-mesher", null, null, GpuMesher.SOURCE);
                }
                break;
            default:
                preAt = 99;
                break;
        }
    }

    public static int program(String name, String vertex, String fragment, String compute) {
        final Integer p = PRE.remove(key(name, vertex, fragment, compute));
        return p != null ? p : link(name, vertex, fragment, compute);
    }

    private static int link(String name, String vertex, String fragment, String compute) {
        final int p = GL20.glCreateProgram();
        final int[] shaders = new int[2];
        int n = 0;
        if (compute != null) {
            shaders[n++] = attach(name, p, 37305, compute);
        } else {
            shaders[n++] = attach(name, p, 35633, vertex);
            shaders[n++] = attach(name, p, 35632, fragment);
        }
        GL20.glLinkProgram(p);
        for (int i = 0; i < n; i++) {
            GL20.glDeleteShader(shaders[i]);
        }
        if (GL20.glGetProgrami(p, 35714) == 0) {
            final String log = GL20.glGetProgramInfoLog(p, 4096);
            GL20.glDeleteProgram(p);
            throw new IllegalStateException(name + " did not link: " + log);
        }
        return p;
    }

    private static int attach(String name, int program, int type, String src) {
        final int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, 35713) == 0) {
            final String log = GL20.glGetShaderInfoLog(s, 4096);
            GL20.glDeleteShader(s);
            throw new IllegalStateException(name + " did not compile: " + log);
        }
        GL20.glAttachShader(program, s);
        return s;
    }

    public static boolean error(String where) {
        final int e = GL11.glGetError();
        if (e != 0) {
            dev.apex.Apex.LOG.warn(
                    "terrain: GL error 0x{} after {}", Integer.toHexString(e), where);
            return true;
        }
        return false;
    }
}
