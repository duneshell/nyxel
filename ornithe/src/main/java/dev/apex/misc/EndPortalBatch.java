package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.Apex;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Camera;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.Vec3d;

public final class EndPortalBatch {
    private EndPortalBatch() {}

    private static final Identifier SKY = new Identifier("textures/environment/end_sky.png");
    private static final Identifier PORTAL = new Identifier("textures/entity/end_portal.png");
    private static final float L = 0.75F;

    private static boolean scope;
    private static boolean failed;
    private static double[] pos = new double[3 * 64];
    private static int count;
    private static float camX, camZ;
    private static final float[] N = new float[16], O = new float[16];
    private static final float[][] COL = new float[16][3];
    private static final double[] COS = new double[16], SIN = new double[16];

    static {
        Random r = new Random(31100L);
        for (int m = 0; m < 16; m++) {
            float n = 16 - m;
            float o = 0.0625F;
            float p = 1.0F / (n + 1.0F);
            if (m == 0) {
                p = 0.1F;
                n = 65.0F;
                o = 0.125F;
            }
            if (m == 1) {
                o = 0.5F;
            }
            float u = (r.nextFloat() * 0.5F + 0.1F) * p;
            float v = (r.nextFloat() * 0.5F + 0.4F) * p;
            float w = (r.nextFloat() * 0.5F + 0.5F) * p;
            if (m == 0) {
                u = v = w = 1.0F * p;
            }
            N[m] = n;
            O[m] = o;
            COL[m][0] = u;
            COL[m][1] = v;
            COL[m][2] = w;
            double a = Math.toRadians((m * m * 4321 + m * 9) * 2.0F);
            COS[m] = Math.cos(a);
            SIN[m] = Math.sin(a);
        }
    }

    public static void begin() {
        count = 0;
        scope = !failed;
    }

    public static boolean add(float cx, float cy, float cz, double d, double e, double f) {
        if (!scope || Math.abs(e + L) < 1.0E-4) {
            return false;
        }
        if (count * 3 + 3 > pos.length) {
            pos = java.util.Arrays.copyOf(pos, pos.length * 2);
        }
        camX = cx;
        camZ = cz;
        pos[count * 3] = d;
        pos[count * 3 + 1] = e;
        pos[count * 3 + 2] = f;
        count++;
        return true;
    }

    public static void end() {
        if (!scope) {
            return;
        }
        scope = false;
        if (count == 0) {
            return;
        }
        try {
            draw();
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("End portal batching failed and is switched off: {}", t.toString());
        }
        count = 0;
    }

    private static void draw() {
        Minecraft mc = Minecraft.getInstance();
        Vec3d off = Camera.offset();
        float ox = (float) off.x, oy = (float) off.y, oz = (float) off.z;
        double time = (float) (Minecraft.getTime() % 700000L) / 700000.0F;
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuilder();

        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        mc.getTextureManager().bind(SKY);
        b.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < count; i++) {
            layer(b, 0, pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], ox, oy, oz, time);
        }
        tess.end();

        mc.getTextureManager().bind(PORTAL);
        GlStateManager.blendFunc(1, 1);
        if (!gpuLayers(ox, oy, oz, time)) {
            b.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < count; i++) {
                for (int m = 1; m < 16; m++) {
                    layer(b, m, pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], ox, oy, oz, time);
                }
            }
            tess.end();
        }

        mc.getTextureManager().bind(SKY);
        GlStateManager.disableBlend();
        GlStateManager.enableLighting();
    }

    private static final int CHUNK = 32;
    private static boolean gpuTried, gpuOk;
    private static int gProg, gVao, gVbo, gQ, gL, gFog;
    private static final java.nio.FloatBuffer QB =
            org.lwjgl.BufferUtils.createFloatBuffer(CHUNK * 4);
    private static final java.nio.FloatBuffer LB =
            org.lwjgl.BufferUtils.createFloatBuffer(CHUNK * 15 * 4);

    private static final String GVS =
            "#version 330 compatibility\n"
                    + "layout(location=0) in vec3 aC;\n"
                    + "uniform vec4 uQ[32];\n"
                    + "out vec2 vC; flat out int vI; out float vE;\n"
                    + "void main() {\n"
                    + "  int i = int(aC.z); vec4 q = uQ[i];\n"
                    + "  vec4 e = gl_ModelViewMatrix * vec4(q.x + aC.x, q.y, q.z + aC.y, 1.0);\n"
                    + "  gl_Position = gl_ProjectionMatrix * e;\n"
                    + "  vC = aC.xy; vI = i; vE = abs(e.z);\n"
                    + "}\n";

    private static final String GFS =
            "#version 330 compatibility\n"
                    + "uniform sampler2D uTex; uniform vec4 uL[480]; uniform vec3 uC[15]; uniform int uFog;\n"
                    + "in vec2 vC; flat in int vI; in float vE;\n"
                    + "void main() {\n"
                    + "  vec3 s = vec3(0.0);\n"
                    + "  for (int m = 0; m < 15; m++) {\n"
                    + "    vec4 l = uL[vI * 15 + m];\n"
                    + "    vec2 uv = vec2(l.z + l.x * vC.x - l.y * vC.y, l.w + l.y * vC.x + l.x * vC.y);\n"
                    + "    s += texture(uTex, uv).rgb * uC[m];\n"
                    + "  }\n"
                    + "  if (uFog != 0) {\n"
                    + "    float f;\n"
                    + "    if (uFog == 1) { f = clamp((gl_Fog.end - vE) * gl_Fog.scale, 0.0, 1.0); }\n"
                    + "    else if (uFog == 2) { f = clamp(exp(-gl_Fog.density * vE), 0.0, 1.0); }\n"
                    + "    else { float d = gl_Fog.density * vE; f = clamp(exp(-d * d), 0.0, 1.0); }\n"
                    + "    s = s * f + 15.0 * (1.0 - f) * gl_Fog.color.rgb;\n"
                    + "  }\n"
                    + "  gl_FragColor = vec4(s, 1.0);\n"
                    + "}\n";

    private static int gShader(int type, String src) {
        final int sh = org.lwjgl.opengl.GL20.glCreateShader(type);
        org.lwjgl.opengl.GL20.glShaderSource(sh, src);
        org.lwjgl.opengl.GL20.glCompileShader(sh);
        if (org.lwjgl.opengl.GL20.glGetShaderi(sh, 35713) == 0) {
            throw new IllegalStateException(
                    "portal shader: " + org.lwjgl.opengl.GL20.glGetShaderInfoLog(sh, 4096));
        }
        return sh;
    }

    private static void gInit() {
        final int v = gShader(35633, GVS), f = gShader(35632, GFS);
        gProg = org.lwjgl.opengl.GL20.glCreateProgram();
        org.lwjgl.opengl.GL20.glAttachShader(gProg, v);
        org.lwjgl.opengl.GL20.glAttachShader(gProg, f);
        org.lwjgl.opengl.GL20.glLinkProgram(gProg);
        if (org.lwjgl.opengl.GL20.glGetProgrami(gProg, 35714) == 0) {
            throw new IllegalStateException(
                    "portal program: " + org.lwjgl.opengl.GL20.glGetProgramInfoLog(gProg, 2048));
        }
        org.lwjgl.opengl.GL20.glDeleteShader(v);
        org.lwjgl.opengl.GL20.glDeleteShader(f);
        gQ = org.lwjgl.opengl.GL20.glGetUniformLocation(gProg, "uQ");
        gL = org.lwjgl.opengl.GL20.glGetUniformLocation(gProg, "uL");
        gFog = org.lwjgl.opengl.GL20.glGetUniformLocation(gProg, "uFog");
        final int uTex = org.lwjgl.opengl.GL20.glGetUniformLocation(gProg, "uTex");
        final int uC = org.lwjgl.opengl.GL20.glGetUniformLocation(gProg, "uC");
        final java.nio.FloatBuffer cols = org.lwjgl.BufferUtils.createFloatBuffer(45);
        for (int m = 1; m < 16; m++) {
            cols.put(CR[m] / 255.0F).put(CG[m] / 255.0F).put(CB[m] / 255.0F);
        }
        cols.flip();
        final java.nio.FloatBuffer corners = org.lwjgl.BufferUtils.createFloatBuffer(CHUNK * 12);
        final float[][] cc = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int i = 0; i < CHUNK; i++) {
            for (int k = 0; k < 4; k++) {
                corners.put(cc[k][0]).put(cc[k][1]).put(i);
            }
        }
        corners.flip();
        final int prevVao = Bindings.vao(),
                prevBuf = Bindings.arrayBuffer(),
                prevProg = Bindings.program();
        try {
            gVao = org.lwjgl.opengl.GL30.glGenVertexArrays();
            gVbo = org.lwjgl.opengl.GL15.glGenBuffers();
            org.lwjgl.opengl.GL30.glBindVertexArray(gVao);
            org.lwjgl.opengl.GL15.glBindBuffer(34962, gVbo);
            org.lwjgl.opengl.GL15.glBufferData(34962, corners, 35044);
            org.lwjgl.opengl.GL20.glVertexAttribPointer(0, 3, 5126, false, 12, 0L);
            org.lwjgl.opengl.GL20.glEnableVertexAttribArray(0);
            org.lwjgl.opengl.GL20.glUseProgram(gProg);
            org.lwjgl.opengl.GL20.glUniform1i(uTex, 0);
            org.lwjgl.opengl.GL20.glUniform3(uC, cols);
        } finally {
            org.lwjgl.opengl.GL20.glUseProgram(prevProg);
            org.lwjgl.opengl.GL30.glBindVertexArray(prevVao);
            org.lwjgl.opengl.GL15.glBindBuffer(34962, prevBuf);
        }
    }

    private static boolean gpuLayers(float ox, float oy, float oz, double time) {
        if (!gpuTried) {
            gpuTried = true;
            try {
                if (!org.lwjgl.opengl.GLContext.getCapabilities().OpenGL33) {
                    throw new IllegalStateException("OpenGL 3.3 not available");
                }
                gInit();
                gpuOk = true;
            } catch (Throwable t) {
                Apex.LOG.warn(
                        "End portal shader unavailable, drawing the 15 layers one by one: {}",
                        t.toString());
            }
        }
        if (!gpuOk) {
            return false;
        }
        final int prevVao = Bindings.vao(), prevProg = Bindings.program();
        try {
            org.lwjgl.opengl.GL30.glBindVertexArray(gVao);
            org.lwjgl.opengl.GL20.glUseProgram(gProg);
            final int fm = dev.apex.terrain.Fog.fogEnabled() ? dev.apex.terrain.Fog.fogMode() : 0;
            org.lwjgl.opengl.GL20.glUniform1i(
                    gFog, fm == 9729 ? 1 : fm == 2048 ? 2 : fm == 2049 ? 3 : 0);
            for (int start = 0; start < count; start += CHUNK) {
                final int n = Math.min(CHUNK, count - start);
                QB.clear();
                LB.clear();
                for (int i = 0; i < n; i++) {
                    final double d = pos[(start + i) * 3],
                            e = pos[(start + i) * 3 + 1],
                            f = pos[(start + i) * 3 + 2];
                    final double q = e + L;
                    QB.put((float) d).put((float) q).put((float) f).put(0.0F);
                    final float r = (float) (-q) + oy;
                    for (int m = 1; m < 16; m++) {
                        final double c = COS[m], sn = SIN[m], iq = O[m] / q;
                        final double cs = -camX + (ox * N[m] / r) * q - camX * q - 0.5 * q;
                        final double ct = -camZ + (oz * N[m] / r) * q - camZ * q - 0.5 * q;
                        final double s0 = d + cs, t0 = f + ct;
                        final double u00 = (c * s0 - sn * t0 + 0.5 * q) * iq;
                        final double v00 = (sn * s0 + c * t0 + 0.5 * q) * iq + time;
                        LB.put((float) (c * iq))
                                .put((float) (sn * iq))
                                .put((float) (u00 - Math.floor(u00)))
                                .put((float) (v00 - Math.floor(v00)));
                    }
                }
                QB.flip();
                LB.flip();
                org.lwjgl.opengl.GL20.glUniform4(gQ, QB);
                org.lwjgl.opengl.GL20.glUniform4(gL, LB);
                org.lwjgl.opengl.GL11.glDrawArrays(org.lwjgl.opengl.GL11.GL_QUADS, 0, 4 * n);
            }
            return true;
        } catch (Throwable t) {
            gpuOk = false;
            Apex.LOG.warn("End portal shader failed and is switched off: {}", t.toString());
            return false;
        } finally {
            try {
                org.lwjgl.opengl.GL20.glUseProgram(prevProg);
                org.lwjgl.opengl.GL30.glBindVertexArray(prevVao);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void layer(
            BufferBuilder b,
            int m,
            double d,
            double e,
            double f,
            float ox,
            float oy,
            float oz,
            double time) {
        final float n = N[m];
        final float r = (float) (-(e + L)) + oy;
        final double o = O[m];
        final double c = COS[m], sn = SIN[m];
        final int cr = CR[m], cg = CG[m], cb = CB[m];
        final double q = e + L;
        final double cs = -camX + (ox * n / r) * q - camX * q - 0.5 * q;
        final double ct = -camZ + (oz * n / r) * q - camZ * q - 0.5 * q;
        final double iq = o / q;
        final double s0 = d + cs, t0 = f + ct;
        final double u00 = (c * s0 - sn * t0 + 0.5 * q) * iq;
        final double v00 = (sn * s0 + c * t0 + 0.5 * q) * iq + time;
        final double dux = c * iq, duz = -sn * iq, dvx = sn * iq, dvz = c * iq;
        b.vertex(d, q, f).texture(u00, v00).color(cr, cg, cb, 255).nextVertex();
        b.vertex(d, q, f + 1.0).texture(u00 + duz, v00 + dvz).color(cr, cg, cb, 255).nextVertex();
        b.vertex(d + 1.0, q, f + 1.0)
                .texture(u00 + dux + duz, v00 + dvx + dvz)
                .color(cr, cg, cb, 255)
                .nextVertex();
        b.vertex(d + 1.0, q, f).texture(u00 + dux, v00 + dvx).color(cr, cg, cb, 255).nextVertex();
    }

    private static final int[] CR = new int[16], CG = new int[16], CB = new int[16];

    static {
        for (int m = 0; m < 16; m++) {
            CR[m] = (int) (COL[m][0] * 255.0F);
            CG[m] = (int) (COL[m][1] * 255.0F);
            CB[m] = (int) (COL[m][2] * 255.0F);
        }
    }
}
