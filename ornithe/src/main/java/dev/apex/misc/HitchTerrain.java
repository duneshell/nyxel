package dev.apex.misc;

import dev.apex.terrain.Fog;
import dev.apex.terrain.Shaders;
import dev.apex.terrain.Terrain;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

final class HitchTerrain {
    private HitchTerrain() {
    }

    static final int HOLE_MAX = 16;
    private static final int TRIANGLES = 4, DEPTH_TEST = 2929, CULL_FACE = 2884, BLEND = 3042, LEQUAL = 515;
    private static final int TEXTURE0 = 33984, TEXTURE_BUFFER = 35882;

    private static boolean linked, broken;
    private static MethodHandle useProgram, createShader, shaderSource, compileShader, getShaderi, shaderLog, createProgram,
            attachShader, linkProgram, getProgrami, programLog, uniformLoc, uniform1i, uniform1f, uniform3i, uniform3f, uniform4f,
            uniform3fv, uniformMat4, genVao, bindVao, activeTexture, bindTexture, multiDraw, enable, disable, depthFunc,
            depthMask, blendFunc, deleteShader;

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args) throws Exception {
        return MethodHandles.publicLookup().findStatic(Class.forName("org.lwjgl.opengl." + cls), name, MethodType.methodType(ret, args));
    }

    private static void link() throws Exception {
        final Class<?> V = void.class, I = int.class, Z = boolean.class, F = float.class;
        useProgram = h("GL20C", "glUseProgram", V, I);
        createShader = h("GL20C", "glCreateShader", I, I);
        shaderSource = h("GL20C", "glShaderSource", V, I, CharSequence.class);
        compileShader = h("GL20C", "glCompileShader", V, I);
        getShaderi = h("GL20C", "glGetShaderi", I, I, I);
        shaderLog = h("GL20C", "glGetShaderInfoLog", String.class, I);
        deleteShader = h("GL20C", "glDeleteShader", V, I);
        createProgram = h("GL20C", "glCreateProgram", I);
        attachShader = h("GL20C", "glAttachShader", V, I, I);
        linkProgram = h("GL20C", "glLinkProgram", V, I);
        getProgrami = h("GL20C", "glGetProgrami", I, I, I);
        programLog = h("GL20C", "glGetProgramInfoLog", String.class, I);
        uniformLoc = h("GL20C", "glGetUniformLocation", I, I, CharSequence.class);
        uniform1i = h("GL20C", "glUniform1i", V, I, I);
        uniform1f = h("GL20C", "glUniform1f", V, I, F);
        uniform3i = h("GL20C", "glUniform3i", V, I, I, I, I);
        uniform3f = h("GL20C", "glUniform3f", V, I, F, F, F);
        uniform4f = h("GL20C", "glUniform4f", V, I, F, F, F, F);
        uniform3fv = h("GL20C", "glUniform3fv", V, I, float[].class);
        uniformMat4 = h("GL20C", "glUniformMatrix4fv", V, I, Z, float[].class);
        genVao = h("GL30C", "glGenVertexArrays", I);
        bindVao = h("GL30C", "glBindVertexArray", V, I);
        activeTexture = h("GL13C", "glActiveTexture", V, I);
        bindTexture = h("GL11C", "glBindTexture", V, I, I);
        multiDraw = h("GL14C", "glMultiDrawArrays", V, I, int[].class, int[].class);
        enable = h("GL11C", "glEnable", V, I);
        disable = h("GL11C", "glDisable", V, I);
        depthFunc = h("GL11C", "glDepthFunc", V, I);
        depthMask = h("GL11C", "glDepthMask", V, Z);
        blendFunc = h("GL14C", "glBlendFuncSeparate", V, I, I, I, I);
    }

    private static String vertexSource() {
        return Shaders.VERTEX.replace("out float vDist;\n", "out float vDist;\nout vec3 vRel;\n")
                .replace("  vDist = length(eye.xyz);\n", "  vDist = length(eye.xyz);\n  vRel = pos;\n");
    }

    private static String fragmentSource() {
        return Shaders.FRAGMENT.replace("in float vDist;\n", "in float vDist;\nin vec3 vRel;\nuniform vec3 uHoles[" + HOLE_MAX + "];\nuniform int uHoleCount;\n")
                .replace("  if (c.a < uCutoff) discard;\n",
                        "  for (int i = 0; i < uHoleCount; i++) {\n"
                                + "    vec3 d = abs(vRel - uHoles[i]);\n"
                                + "    if (d.x < 0.501 && d.y < 0.501 && d.z < 0.501) discard;\n"
                                + "  }\n"
                                + "  if (c.a < uCutoff) discard;\n");
    }

    private static int program, vao;
    private static int uMV, uProj, uCamInt, uCamFrac, uCutoff, uFogMode, uFogColor, uFog, uOpaque, uHoleCount, uHoles;

    private static int compile(int type, String src) throws Throwable {
        final int s = (int) createShader.invoke(type);
        shaderSource.invoke(s, (CharSequence) src);
        compileShader.invoke(s);
        if ((int) getShaderi.invoke(s, 35713) == 0) {
            final String log = (String) shaderLog.invoke(s);
            deleteShader.invoke(s);
            throw new IllegalStateException("hitch terrain shader: " + log);
        }
        return s;
    }

    private static void build() throws Throwable {
        final int vs = compile(35633, vertexSource()), fs = compile(35632, fragmentSource());
        program = (int) createProgram.invoke();
        attachShader.invoke(program, vs);
        attachShader.invoke(program, fs);
        linkProgram.invoke(program);
        deleteShader.invoke(vs);
        deleteShader.invoke(fs);
        if ((int) getProgrami.invoke(program, 35714) == 0) {
            throw new IllegalStateException("hitch terrain link: " + programLog.invoke(program));
        }
        useProgram.invoke(program);
        uniform1i.invoke((int) uniformLoc.invoke(program, (CharSequence) "uAtlas"), 0);
        uniform1i.invoke((int) uniformLoc.invoke(program, (CharSequence) "uLight"), 1);
        uniform1i.invoke((int) uniformLoc.invoke(program, (CharSequence) "uVerts"), 2);
        uniform1i.invoke((int) uniformLoc.invoke(program, (CharSequence) "uPages"), 3);
        useProgram.invoke(0);
        uMV = loc("uMV");
        uProj = loc("uProj");
        uCamInt = loc("uCamInt");
        uCamFrac = loc("uCamFrac");
        uCutoff = loc("uCutoff");
        uFogMode = loc("uFogMode");
        uFogColor = loc("uFogColor");
        uFog = loc("uFog");
        uOpaque = loc("uOpaque");
        uHoleCount = loc("uHoleCount");
        uHoles = loc("uHoles");
        vao = (int) genVao.invoke();
    }

    private static int loc(String n) throws Throwable {
        return (int) uniformLoc.invoke(program, (CharSequence) n);
    }

    private static Terrain.Snap last;
    private static volatile int fogModeNow;
    private static volatile float fogStartNow, fogEndNow, fogDensityNow;

    static Terrain.Snap snapshot() {
        final Terrain t = dev.apex.mc.Renderer.terrain();
        if (t == null) {
            return last = null;
        }
        fogModeNow = Fog.fogEnabled() ? Fog.fogMode() : 0;
        fogStartNow = Fog.terrainStart();
        fogEndNow = Fog.fogEnd();
        fogDensityNow = Fog.fogDensity();
        return last = t.snapshot();
    }

    private static volatile float[] holeW = new float[HOLE_MAX * 3];
    private static volatile int holeN;

    static void setHoles(int[] xyz, int n) {
        final int m = Math.min(n, HOLE_MAX);
        final float[] w = new float[HOLE_MAX * 3];
        for (int i = 0; i < m; i++) {
            w[i * 3] = xyz[i * 3] + 0.5F;
            w[i * 3 + 1] = xyz[i * 3 + 1] + 0.5F;
            w[i * 3 + 2] = xyz[i * 3 + 2] + 0.5F;
        }
        holeW = w;
        holeN = m;
    }

    static boolean ready() {
        return !broken && last != null && last.n > 0;
    }

    private static float[] planes(float[] mv, float[] pj) {
        final float[] m = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float s = 0;
                for (int k = 0; k < 4; k++) {
                    s += pj[k * 4 + r] * mv[c * 4 + k];
                }
                m[c * 4 + r] = s;
            }
        }
        final float[] p = new float[24];
        for (int i = 0; i < 3; i++) {
            for (int s = 0; s < 2; s++) {
                final float sg = s == 0 ? 1.0F : -1.0F;
                final int o = (i * 2 + s) * 4;
                p[o] = m[3] + sg * m[i];
                p[o + 1] = m[7] + sg * m[4 + i];
                p[o + 2] = m[11] + sg * m[8 + i];
                p[o + 3] = m[15] + sg * m[12 + i];
                final float len = (float) Math.sqrt(p[o] * p[o] + p[o + 1] * p[o + 1] + p[o + 2] * p[o + 2]);
                if (len > 0) {
                    p[o] /= len;
                    p[o + 1] /= len;
                    p[o + 2] /= len;
                    p[o + 3] /= len;
                }
            }
        }
        return p;
    }

    private static boolean inside(float[] p, float x, float y, float z) {
        for (int i = 0; i < 6; i++) {
            final int o = i * 4;
            final float nx = p[o], ny = p[o + 1], nz = p[o + 2];
            final float px = nx >= 0 ? x + 16 : x, py = ny >= 0 ? y + 16 : y, pz = nz >= 0 ? z + 16 : z;
            if (nx * px + ny * py + nz * pz + p[o + 3] < 0) {
                return false;
            }
        }
        return true;
    }

    private static int[] firsts = new int[4096], counts = new int[4096];

    static boolean draw(Terrain.Snap snap, float[] mv, float[] pj, double cx, double cy, double cz, boolean sorted, long hitch) {
        if (snap == null || snap.n == 0 || broken) {
            return false;
        }
        snap.acquire();
        try {
            if (!linked) {
                link();
                linked = true;
                build();
            }
            final float[] pl = planes(mv, pj);
            final int ix = (int) Math.floor(cx), iy = (int) Math.floor(cy), iz = (int) Math.floor(cz);
            enable.invoke(DEPTH_TEST);
            depthFunc.invoke(LEQUAL);
            enable.invoke(CULL_FACE);
            if (sorted) {
                enable.invoke(BLEND);
                blendFunc.invoke(770, 771, 1, 771);
                depthMask.invoke(false);
            } else {
                disable.invoke(BLEND);
                depthMask.invoke(true);
            }
            useProgram.invoke(program);
            bindVao.invoke(vao);
            activeTexture.invoke(TEXTURE0 + 2);
            bindTexture.invoke(TEXTURE_BUFFER, snap.vertTex);
            activeTexture.invoke(TEXTURE0 + 3);
            bindTexture.invoke(TEXTURE_BUFFER, snap.pageTex);
            activeTexture.invoke(TEXTURE0);
            uniformMat4.invoke(uMV, false, mv);
            uniformMat4.invoke(uProj, false, pj);
            uniform3i.invoke(uCamInt, ix, iy, iz);
            uniform3f.invoke(uCamFrac, (float) (cx - ix), (float) (cy - iy), (float) (cz - iz));
            final int mode = fogModeNow;
            uniform1i.invoke(uFogMode, mode == 9729 ? 1 : mode == 2048 ? 2 : mode == 2049 ? 3 : 0);
            uniform4f.invoke(uFogColor, Fog.red, Fog.green, Fog.blue, 1.0F);
            uniform3f.invoke(uFog, fogStartNow, fogEndNow, fogDensityNow);
            final int hn = holeN;
            final float[] hw = holeW;
            final float[] rel = new float[HOLE_MAX * 3];
            for (int i = 0; i < hn; i++) {
                rel[i * 3] = (float) (hw[i * 3] - cx);
                rel[i * 3 + 1] = (float) (hw[i * 3 + 1] - cy);
                rel[i * 3 + 2] = (float) (hw[i * 3 + 2] - cz);
            }
            uniform1i.invoke(uHoleCount, hn);
            uniform3fv.invoke(uHoles, rel);
            boolean drew = false;
            if (sorted) {
                uniform1i.invoke(uOpaque, 0);
                uniform1f.invoke(uCutoff, 0.0F);
                drew = drawSorted(snap, pl, cx, cy, cz);
            } else {
                uniform1i.invoke(uOpaque, 1);
                for (int layer = 0; layer < 3; layer++) {
                    uniform1f.invoke(uCutoff, layer == 0 ? 0.0F : 0.1F);
                    drew |= drawLayer(snap, pl, cx, cy, cz, layer);
                }
            }
            bindVao.invoke(0);
            useProgram.invoke(0);
            depthMask.invoke(true);
            if (sorted) {
                disable.invoke(BLEND);
            }
            return drew;
        } catch (Throwable t) {
            broken = true;
            dev.apex.Apex.LOG.warn("hitch terrain: switched off ({})", t.toString());
            return false;
        } finally {
            snap.release();
        }
    }

    private static boolean drawLayer(Terrain.Snap snap, float[] pl, double cx, double cy, double cz, int layer) throws Throwable {
        final int[] d = snap.data;
        int n = 0;
        for (int k = 0; k < snap.n; k++) {
            final int o = k * Terrain.Snap.STRIDE;
            if (!inside(pl, (float) (d[o] * 16 - cx), (float) (d[o + 1] * 16 - cy), (float) (d[o + 2] * 16 - cz))) {
                continue;
            }
            final int base = d[o + 3] * 32;
            for (int f = 0; f < 7; f++) {
                final int c = d[o + 27 + layer * 7 + f];
                if (c > 0) {
                    if (n == firsts.length) {
                        firsts = java.util.Arrays.copyOf(firsts, n * 2);
                        counts = java.util.Arrays.copyOf(counts, n * 2);
                    }
                    firsts[n] = (base + d[o + 6 + layer * 7 + f]) * 6;
                    counts[n++] = c * 6;
                }
            }
        }
        if (n == 0) {
            return false;
        }
        multiDraw.invoke(TRIANGLES, java.util.Arrays.copyOf(firsts, n), java.util.Arrays.copyOf(counts, n));
        return true;
    }

    private static boolean drawSorted(Terrain.Snap snap, float[] pl, double cx, double cy, double cz) throws Throwable {
        final int[] d = snap.data;
        final long[] key = new long[snap.n];
        int m = 0;
        for (int k = 0; k < snap.n; k++) {
            final int o = k * Terrain.Snap.STRIDE;
            if (d[o + 5] == 0) {
                continue;
            }
            final float x = (float) (d[o] * 16 - cx), y = (float) (d[o + 1] * 16 - cy), z = (float) (d[o + 2] * 16 - cz);
            if (!inside(pl, x, y, z)) {
                continue;
            }
            final float dx = x + 8, dy = y + 8, dz = z + 8;
            key[m++] = (long) Float.floatToIntBits(dx * dx + dy * dy + dz * dz) << 32 | k;
        }
        if (m == 0) {
            return false;
        }
        java.util.Arrays.sort(key, 0, m);
        final int[] f = new int[m], c = new int[m];
        for (int i = 0; i < m; i++) {
            final int o = (int) key[m - 1 - i] * Terrain.Snap.STRIDE;
            f[i] = (d[o + 3] * 32 + d[o + 4]) * 6;
            c[i] = d[o + 5] * 6;
        }
        multiDraw.invoke(TRIANGLES, f, c);
        return true;
    }
}
