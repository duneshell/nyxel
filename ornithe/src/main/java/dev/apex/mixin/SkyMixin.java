package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class SkyMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private TextureManager textureManager;
    @Shadow private ClientWorld world;
    @Shadow private boolean useVbo;
    @Shadow private int starsGlList, lightSkyGlList, darkSkyGlList;
    @Shadow private VertexBuffer starsBuffer, lightSkyBuffer, darkSkyBuffer;
    @Shadow @Final private static Identifier MOON_PHASES_LOCATION;
    @Shadow @Final private static Identifier SUN_LOCATION;

    @Unique private static boolean apex$failed;
    @Unique private static int apex$sun = -1;
    @Unique private static final int[] APEX_MOON = new int[8];

    @Unique
    private static void apex$lists() {
        if (apex$sun != -1) {
            return;
        }
        final float o = 30.0F;
        apex$sun = GL11.glGenLists(1);
        GL11.glNewList(apex$sun, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F);
        GL11.glVertex3f(-o, 100.0F, -o);
        GL11.glTexCoord2f(1.0F, 0.0F);
        GL11.glVertex3f(o, 100.0F, -o);
        GL11.glTexCoord2f(1.0F, 1.0F);
        GL11.glVertex3f(o, 100.0F, o);
        GL11.glTexCoord2f(0.0F, 1.0F);
        GL11.glVertex3f(-o, 100.0F, o);
        GL11.glEnd();
        GL11.glEndList();
        final float m = 20.0F;
        for (int x = 0; x < 8; x++) {
            final int t = x % 4;
            final int u = x / 4 % 2;
            final float s = (t + 0) / 4.0F;
            final float v = (u + 0) / 2.0F;
            final float w = (t + 1) / 4.0F;
            final float y = (u + 1) / 2.0F;
            APEX_MOON[x] = GL11.glGenLists(1);
            GL11.glNewList(APEX_MOON[x], GL11.GL_COMPILE);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glTexCoord2f(w, y);
            GL11.glVertex3f(-m, -100.0F, m);
            GL11.glTexCoord2f(s, y);
            GL11.glVertex3f(m, -100.0F, m);
            GL11.glTexCoord2f(s, v);
            GL11.glVertex3f(m, -100.0F, -m);
            GL11.glTexCoord2f(w, v);
            GL11.glVertex3f(-m, -100.0F, -m);
            GL11.glEnd();
            GL11.glEndList();
        }
    }

    @Inject(method = "renderSky(FI)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$sky(float f, int i, CallbackInfo ci) {
        if (apex$fogCovers(f)) {
            GlStateManager.blendFuncSeparate(770, 1, 1, 0);
            GlStateManager.disableBlend();
            GlStateManager.enableAlphaTest();
            GlStateManager.enableFog();
            Lighting.turnOff();
            GlStateManager.enableTexture();
            GlStateManager.depthMask(true);
            ci.cancel();
            return;
        }
        if (!ApexConfig.skyRender && this.minecraft.world.dimension.isOverworld()) {
            ci.cancel();
            return;
        }
        if (this.minecraft.world.dimension.isOverworld()
                && this.minecraft.world.dimension.getId() != 1
                && dev.apex.misc.FrameHold.skipping(f, 0)) {
            GlStateManager.blendFuncSeparate(770, 1, 1, 0);
            GlStateManager.disableBlend();
            GlStateManager.enableAlphaTest();
            GlStateManager.enableFog();
            Lighting.turnOff();
            GlStateManager.enableTexture();
            GlStateManager.depthMask(true);
            ci.cancel();
            return;
        }
        if (apex$failed
                || !this.minecraft.world.dimension.isOverworld()
                || this.minecraft.world.dimension.getId() == 1) {
            return;
        }
        try {
            apex$lists();
            this.apex$draw(f, i);
            ci.cancel();
        } catch (Throwable t) {
            apex$failed = true;
            Apex.LOG.warn("Direct sky switched off", t);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    @Unique
    private boolean apex$fogCovers(float f) {
        try {
            final net.minecraft.entity.Entity e = this.minecraft.getCamera();
            if (e == null) {
                return false;
            }
            if (e instanceof net.minecraft.entity.living.LivingEntity
                    && ((net.minecraft.entity.living.LivingEntity) e)
                            .hasStatusEffect(
                                    net.minecraft.entity.living.effect.StatusEffect.BLINDNESS)) {
                return true;
            }
            return net.minecraft.client.render.Camera.getBlockInside(this.minecraft.world, e, f)
                    .getMaterial()
                    .isLiquid();
        } catch (Throwable t) {
            return false;
        }
    }

    @Unique
    private void apex$vbo(VertexBuffer buffer) {
        buffer.bind();
        GL11.glEnableClientState(32884);
        GL11.glVertexPointer(3, 5126, 12, 0L);
        buffer.draw(7);
        buffer.unbind();
        GL11.glDisableClientState(32884);
    }

    @Unique
    private void apex$draw(float f, int i) {
        GlStateManager.disableTexture();
        Vec3d vec3d = this.world.getSkyColor(this.minecraft.getCamera(), f);
        float g = (float) vec3d.x;
        float h = (float) vec3d.y;
        float j = (float) vec3d.z;
        if (i != 2) {
            float k = (g * 30.0F + h * 59.0F + j * 11.0F) / 100.0F;
            float l = (g * 30.0F + h * 70.0F) / 100.0F;
            float m = (g * 30.0F + j * 70.0F) / 100.0F;
            g = k;
            h = l;
            j = m;
        }

        GlStateManager.color3f(g, h, j);
        GlStateManager.depthMask(false);
        GlStateManager.enableFog();
        GlStateManager.color3f(g, h, j);
        if (this.useVbo) {
            this.apex$vbo(this.lightSkyBuffer);
        } else {
            GlStateManager.callList(this.lightSkyGlList);
        }

        GlStateManager.disableFog();
        GlStateManager.disableAlphaTest();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        Lighting.turnOff();
        float[] fs = this.world.dimension.getBackgroundColor(this.world.getTimeOfDay(f), f);
        if (fs != null) {
            GlStateManager.disableTexture();
            GlStateManager.shadeModel(7425);
            GlStateManager.pushMatrix();
            GlStateManager.rotatef(90.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotatef(
                    MathHelper.sin(this.world.getSunAngle(f)) < 0.0F ? 180.0F : 0.0F,
                    0.0F,
                    0.0F,
                    1.0F);
            GlStateManager.rotatef(90.0F, 0.0F, 0.0F, 1.0F);
            float n = fs[0];
            float o = fs[1];
            float p = fs[2];
            if (i != 2) {
                float q = (n * 30.0F + o * 59.0F + p * 11.0F) / 100.0F;
                float r = (n * 30.0F + o * 70.0F) / 100.0F;
                float s = (n * 30.0F + p * 70.0F) / 100.0F;
                n = q;
                o = r;
                p = s;
            }

            final com.mojang.blaze3d.vertex.Tessellator tess =
                    com.mojang.blaze3d.vertex.Tessellator.getInstance();
            final com.mojang.blaze3d.vertex.BufferBuilder bb = tess.getBuilder();
            bb.begin(6, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
            bb.vertex(0.0, 100.0, 0.0).color(n, o, p, fs[3]).nextVertex();
            for (int u = 0; u <= 16; u++) {
                float s = u * (float) Math.PI * 2.0F / 16.0F;
                float v = MathHelper.sin(s);
                float w = MathHelper.cos(s);
                bb.vertex(v * 120.0F, w * 120.0F, -w * 40.0F * fs[3])
                        .color(fs[0], fs[1], fs[2], 0.0F)
                        .nextVertex();
            }
            tess.end();
            GlStateManager.popMatrix();
            GlStateManager.shadeModel(7424);
        }

        GlStateManager.enableTexture();
        GlStateManager.blendFuncSeparate(770, 1, 1, 0);
        GlStateManager.pushMatrix();
        float n = 1.0F - this.world.getRain(f);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, n);
        GlStateManager.rotatef(-90.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(this.world.getTimeOfDay(f) * 360.0F, 1.0F, 0.0F, 0.0F);
        this.textureManager.bind(SUN_LOCATION);
        GL11.glCallList(apex$sun);
        this.textureManager.bind(MOON_PHASES_LOCATION);
        GL11.glCallList(APEX_MOON[this.world.getMoonPhase() & 7]);
        GlStateManager.disableTexture();
        float z = this.world.getStarBrightness(f) * n;
        if (z > 0.0F) {
            GlStateManager.color4f(z, z, z, z);
            if (this.useVbo) {
                this.apex$vbo(this.starsBuffer);
            } else {
                GlStateManager.callList(this.starsGlList);
            }
        }

        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableFog();
        GlStateManager.popMatrix();
        GlStateManager.disableTexture();
        GlStateManager.color3f(0.0F, 0.0F, 0.0F);
        double d = this.minecraft.player.getEyePosition(f).y - this.world.getHorizonHeight();
        if (d < 0.0) {
            GlStateManager.pushMatrix();
            GlStateManager.translatef(0.0F, 12.0F, 0.0F);
            if (this.useVbo) {
                this.apex$vbo(this.darkSkyBuffer);
            } else {
                GlStateManager.callList(this.darkSkyGlList);
            }

            GlStateManager.popMatrix();
            float q = -((float) (d + 65.0));
            float s = q;
            GL11.glColor4f(0.0F, 0.0F, 0.0F, 1.0F);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex3f(-1.0F, s, 1.0F);
            GL11.glVertex3f(1.0F, s, 1.0F);
            GL11.glVertex3f(1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, -1.0F);
            GL11.glVertex3f(1.0F, -1.0F, -1.0F);
            GL11.glVertex3f(1.0F, s, -1.0F);
            GL11.glVertex3f(-1.0F, s, -1.0F);
            GL11.glVertex3f(1.0F, -1.0F, -1.0F);
            GL11.glVertex3f(1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(1.0F, s, 1.0F);
            GL11.glVertex3f(1.0F, s, -1.0F);
            GL11.glVertex3f(-1.0F, s, -1.0F);
            GL11.glVertex3f(-1.0F, s, 1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, -1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, -1.0F);
            GL11.glVertex3f(-1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(1.0F, -1.0F, 1.0F);
            GL11.glVertex3f(1.0F, -1.0F, -1.0F);
            GL11.glEnd();
        }

        if (this.world.dimension.hasGround()) {
            GlStateManager.color3f(g * 0.2F + 0.04F, h * 0.2F + 0.04F, j * 0.6F + 0.1F);
        } else {
            GlStateManager.color3f(g, h, j);
        }

        GlStateManager.pushMatrix();
        GlStateManager.translatef(0.0F, -((float) (d - 16.0)), 0.0F);
        GlStateManager.callList(this.darkSkyGlList);
        GlStateManager.popMatrix();
        GlStateManager.enableTexture();
        GlStateManager.depthMask(true);
    }
}
