package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class RainMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private Random random;
    @Shadow private int ticks;
    @Shadow private float[] weatherChunkDistanceNormalizedX;
    @Shadow private float[] weatherChunkDistanceNormalizedY;
    @Shadow @Final private static Identifier RAIN_TEXTURE_LOCATION;
    @Shadow @Final private static Identifier SNOW_TEXTURE_LOCATION;

    @Shadow
    public abstract void enableLightMap();

    @Shadow
    public abstract void disableLightMap();

    @Unique
    private final int[] apex$cq = new int[1024],
            apex$cp = new int[1024],
            apex$cj = new int[1024],
            apex$cl = new int[1024],
            apex$stamp = new int[1024],
            apex$u = new int[1024],
            apex$light = new int[1024];
    @Unique private final byte[] apex$type = new byte[1024];
    @Unique private final double[] apex$r = new double[4 * 1024];
    @Unique private World apex$world;
    @Unique private boolean apex$failed;

    @Inject(method = "renderSnowAndRain(F)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$rain(float f, CallbackInfo ci) {
        if (!ApexConfig.weatherRender) {
            ci.cancel();
            return;
        }
        if (this.apex$failed) {
            return;
        }
        ci.cancel();
        World world = this.minecraft.world;
        float g = world.getRain(f);
        if (g <= 0.0F) {
            return;
        }
        if (world != this.apex$world) {
            this.apex$world = world;
            java.util.Arrays.fill(this.apex$type, (byte) -2);
        }
        this.enableLightMap();
        Entity entity = this.minecraft.getCamera();
        int i = MathHelper.floor(entity.x);
        int j = MathHelper.floor(entity.y);
        int k = MathHelper.floor(entity.z);
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder bufferBuilder = tessellator.getBuilder();
        GlStateManager.disableCull();
        GL11.glNormal3f(0.0F, 1.0F, 0.0F);
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.alphaFunc(516, 0.1F);
        double d = entity.prevTickX + (entity.x - entity.prevTickX) * f;
        double e = entity.prevTickY + (entity.y - entity.prevTickY) * f;
        double h = entity.prevTickZ + (entity.z - entity.prevTickZ) * f;
        int l = MathHelper.floor(e);
        int m = 5;
        if (this.minecraft.options.fancyGraphics) {
            m = 10;
        }
        int n = -1;
        float o = this.ticks + f;
        bufferBuilder.offset(-d, -e, -h);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        BlockPos.Mutable mutable = new BlockPos.Mutable();

        try {
            for (int p = k - m; p <= k + m; p++) {
                for (int q = i - m; q <= i + m; q++) {
                    int r = (p - k + 16) * 32 + q - i + 16;
                    double s = this.weatherChunkDistanceNormalizedX[r] * 0.5;
                    double t = this.weatherChunkDistanceNormalizedY[r] * 0.5;
                    int slot = (p & 31) << 5 | (q & 31);
                    if (this.apex$type[slot] == -2
                            || this.apex$cq[slot] != q
                            || this.apex$cp[slot] != p
                            || this.apex$cj[slot] != j
                            || this.apex$cl[slot] != l
                            || this.ticks - this.apex$stamp[slot] >= 5
                            || this.ticks < this.apex$stamp[slot]) {
                        this.apex$refresh(world, mutable, slot, q, p, j, l, m);
                    }
                    int type = this.apex$type[slot];
                    if (type < 0) {
                        continue;
                    }
                    int u = this.apex$u[slot];
                    int v = j - m;
                    int w = j + m;
                    if (v < u) {
                        v = u;
                    }
                    if (w < u) {
                        w = u;
                    }
                    if (v == w) {
                        continue;
                    }
                    if (type == 0) {
                        if (n != 0) {
                            if (n >= 0) {
                                tessellator.end();
                            }
                            n = 0;
                            this.minecraft.getTextureManager().bind(RAIN_TEXTURE_LOCATION);
                            bufferBuilder.begin(7, DefaultVertexFormat.PARTICLE);
                        }
                        double z =
                                ((double)
                                                        (this.ticks
                                                                        + q * q * 3121
                                                                        + q * 45238971
                                                                        + p * p * 418711
                                                                        + p * 13761
                                                                & 31)
                                                + f)
                                        / 32.0
                                        * (3.0 + this.apex$r[slot * 4]);
                        double aa = q + 0.5F - entity.x;
                        double ab = p + 0.5F - entity.z;
                        float ac = MathHelper.sqrt(aa * aa + ab * ab) / m;
                        float ad = ((1.0F - ac * ac) * 0.5F + 0.5F) * g;
                        int ae = this.apex$light[slot];
                        int af = ae >> 16 & 65535;
                        int ag = ae & 65535;
                        bufferBuilder
                                .vertex(q - s + 0.5, v, p - t + 0.5)
                                .texture(0.0, v * 0.25 + z)
                                .color(1.0F, 1.0F, 1.0F, ad)
                                .texture2(af, ag)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q + s + 0.5, v, p + t + 0.5)
                                .texture(1.0, v * 0.25 + z)
                                .color(1.0F, 1.0F, 1.0F, ad)
                                .texture2(af, ag)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q + s + 0.5, w, p + t + 0.5)
                                .texture(1.0, w * 0.25 + z)
                                .color(1.0F, 1.0F, 1.0F, ad)
                                .texture2(af, ag)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q - s + 0.5, w, p - t + 0.5)
                                .texture(0.0, w * 0.25 + z)
                                .color(1.0F, 1.0F, 1.0F, ad)
                                .texture2(af, ag)
                                .nextVertex();
                    } else {
                        if (n != 1) {
                            if (n >= 0) {
                                tessellator.end();
                            }
                            n = 1;
                            this.minecraft.getTextureManager().bind(SNOW_TEXTURE_LOCATION);
                            bufferBuilder.begin(7, DefaultVertexFormat.PARTICLE);
                        }
                        double z = ((this.ticks & 511) + f) / 512.0F;
                        double aa =
                                this.apex$r[slot * 4]
                                        + o * 0.01 * (float) this.apex$r[slot * 4 + 1];
                        double ab =
                                this.apex$r[slot * 4 + 2]
                                        + o * (float) this.apex$r[slot * 4 + 3] * 0.001;
                        double ah = q + 0.5F - entity.x;
                        double ai = p + 0.5F - entity.z;
                        float aj = MathHelper.sqrt(ah * ah + ai * ai) / m;
                        float ak = ((1.0F - aj * aj) * 0.3F + 0.5F) * g;
                        int al = (this.apex$light[slot] * 3 + 15728880) / 4;
                        int am = al >> 16 & 65535;
                        int an = al & 65535;
                        bufferBuilder
                                .vertex(q - s + 0.5, v, p - t + 0.5)
                                .texture(0.0 + aa, v * 0.25 + z + ab)
                                .color(1.0F, 1.0F, 1.0F, ak)
                                .texture2(am, an)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q + s + 0.5, v, p + t + 0.5)
                                .texture(1.0 + aa, v * 0.25 + z + ab)
                                .color(1.0F, 1.0F, 1.0F, ak)
                                .texture2(am, an)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q + s + 0.5, w, p + t + 0.5)
                                .texture(1.0 + aa, w * 0.25 + z + ab)
                                .color(1.0F, 1.0F, 1.0F, ak)
                                .texture2(am, an)
                                .nextVertex();
                        bufferBuilder
                                .vertex(q - s + 0.5, w, p - t + 0.5)
                                .texture(0.0 + aa, w * 0.25 + z + ab)
                                .color(1.0F, 1.0F, 1.0F, ak)
                                .texture2(am, an)
                                .nextVertex();
                    }
                }
            }
        } catch (RuntimeException ex) {
            this.apex$failed = true;
            Apex.LOG.warn("Rain cache switched off after an error: {}", ex.toString());
        }

        if (n >= 0) {
            tessellator.end();
        }
        bufferBuilder.offset(0.0, 0.0, 0.0);
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.alphaFunc(516, 0.1F);
        this.disableLightMap();
    }

    @Unique
    private void apex$refresh(
            World world, BlockPos.Mutable mutable, int slot, int q, int p, int j, int l, int m) {
        this.apex$cq[slot] = q;
        this.apex$cp[slot] = p;
        this.apex$cj[slot] = j;
        this.apex$cl[slot] = l;
        this.apex$stamp[slot] = this.ticks;
        mutable.set(q, 0, p);
        Biome biome = world.getBiome(mutable);
        if (!(biome.canRain() || biome.canSnow())) {
            this.apex$type[slot] = -1;
            return;
        }
        int u = world.getPrecipitationHeight(mutable).getY();
        this.apex$u[slot] = u;
        int v = j - m;
        int w = j + m;
        if (v < u) {
            v = u;
        }
        if (w < u) {
            w = u;
        }
        int x = u;
        if (x < l) {
            x = l;
        }
        if (v == w) {
            this.apex$type[slot] = -1;
            return;
        }
        this.random.setSeed(q * q * 3121 + q * 45238971 ^ p * p * 418711 + p * 13761);
        mutable.set(q, v, p);
        float y = biome.getTemperature(mutable);
        mutable.set(q, x, p);
        if (world.getBiomeSource().getTemperature(y, u) >= 0.15F) {
            this.apex$type[slot] = 0;
            this.apex$r[slot * 4] = this.random.nextDouble();
            this.apex$light[slot] = world.getLightColor(mutable, 0);
        } else {
            this.apex$type[slot] = 1;
            this.apex$r[slot * 4] = this.random.nextDouble();
            this.apex$r[slot * 4 + 1] = this.random.nextGaussian();
            this.apex$r[slot * 4 + 2] = this.random.nextDouble();
            this.apex$r[slot * 4 + 3] = this.random.nextGaussian();
            this.apex$light[slot] = world.getLightColor(mutable, 0);
        }
    }
}
