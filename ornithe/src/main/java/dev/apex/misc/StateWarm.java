package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

final class StateWarm {
    private StateWarm() {}

    private static int step, vao;
    private static boolean off;

    static void frame() {
        if (off || step >= 9 || !dev.apex.terrain.Gpu.prelinked()) {
            return;
        }
        GL11.glEnable(3089);
        GL11.glScissor(0, 0, 0, 0);
        try {
            final int s = step++;
            if (s < 4) {
                terrain(s < 2 ? "terrain" : "terrain-solid", (s & 1) == 1);
            } else {
                sky(s - 4);
            }
        } catch (Throwable t) {
            off = true;
        } finally {
            GL11.glDisable(3089);
        }
    }

    private static void terrain(String name, boolean translucent) {
        final int p = dev.apex.terrain.Gpu.prelinked(name);
        if (p == 0) {
            return;
        }
        if (vao == 0) {
            vao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(vao);
            final int vbo = GL15.glGenBuffers();
            GL15.glBindBuffer(34962, vbo);
            final java.nio.FloatBuffer nm = BufferUtils.createFloatBuffer(2);
            nm.put(0.0F).put(1.0F).flip();
            GL15.glBufferData(34962, nm, 35044);
            GL20.glVertexAttribPointer(0, 1, 5126, false, 0, 0L);
            GL33.glVertexAttribDivisor(0, 1);
            GL20.glEnableVertexAttribArray(0);
        } else {
            GL30.glBindVertexArray(vao);
        }
        GL20.glUseProgram(p);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "uAtlas"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "uLight"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "uVerts"), 2);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "uPages"), 3);
        if (translucent) {
            GL11.glEnable(3042);
            GL14.glBlendFuncSeparate(770, 771, 1, 0);
            GL11.glDepthMask(false);
        } else {
            GL11.glDisable(3042);
            GL11.glDepthMask(true);
        }
        GL31.glDrawArraysInstanced(4, 0, 3, 1);
        GL20.glUseProgram(0);
        GL30.glBindVertexArray(0);
        GL15.glBindBuffer(34962, 0);
        back();
    }

    private static void sky(int i) {
        final boolean wBlend = LegionState.blend,
                wAlpha = LegionState.alpha,
                wCull = LegionState.cull,
                wFog = dev.apex.terrain.Fog.fogEnabled(),
                wTex = LegionState.tex0On,
                wMask = LegionState.depthMask;
        final int wS = LegionState.blendSrc,
                wD = LegionState.blendDst,
                wSA = LegionState.blendSrcA,
                wDA = LegionState.blendDstA;
        final boolean tex = i >= 2, fog = i == 0 || i >= 3;
        if (i == 1 || i == 2) {
            GlStateManager.enableBlend();
            GlStateManager.blendFuncSeparate(770, i == 1 ? 771 : 1, 1, 0);
            GlStateManager.disableAlphaTest();
        } else {
            GlStateManager.disableBlend();
            GlStateManager.enableAlphaTest();
        }
        if (i == 3) {
            GlStateManager.enableBlend();
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            GlStateManager.disableCull();
        }
        if (fog) {
            GlStateManager.enableFog();
        } else {
            GlStateManager.disableFog();
        }
        if (tex) {
            GlStateManager.enableTexture();
        } else {
            GlStateManager.disableTexture();
        }
        GlStateManager.depthMask(i >= 3);
        final Tessellator t = Tessellator.getInstance();
        final BufferBuilder b = t.getBuilder();
        b.begin(7, tex ? DefaultVertexFormat.POSITION_TEX : DefaultVertexFormat.POSITION_COLOR);
        for (int k = 0; k < 4; k++) {
            if (tex) {
                b.vertex(0.0, 0.0, 0.0).texture(0.0F, 0.0F).nextVertex();
            } else {
                b.vertex(0.0, 0.0, 0.0).color(255, 255, 255, 255).nextVertex();
            }
        }
        t.end();
        if (wBlend) {
            GlStateManager.enableBlend();
        } else {
            GlStateManager.disableBlend();
        }
        GlStateManager.blendFuncSeparate(wS, wD, wSA, wDA);
        if (wAlpha) {
            GlStateManager.enableAlphaTest();
        } else {
            GlStateManager.disableAlphaTest();
        }
        if (wCull) {
            GlStateManager.enableCull();
        } else {
            GlStateManager.disableCull();
        }
        if (wFog) {
            GlStateManager.enableFog();
        } else {
            GlStateManager.disableFog();
        }
        if (wTex) {
            GlStateManager.enableTexture();
        } else {
            GlStateManager.disableTexture();
        }
        GlStateManager.depthMask(wMask);
    }

    private static void back() {
        if (LegionState.blend) {
            GL11.glEnable(3042);
        } else {
            GL11.glDisable(3042);
        }
        GL14.glBlendFuncSeparate(
                LegionState.blendSrc,
                LegionState.blendDst,
                LegionState.blendSrcA,
                LegionState.blendDstA);
        GL11.glDepthMask(LegionState.depthMask);
    }
}
