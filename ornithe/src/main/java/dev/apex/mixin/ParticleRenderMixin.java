package dev.apex.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Particle.class, priority = 2000)
public abstract class ParticleRenderMixin implements dev.apex.misc.ParticleFork.Lit {
    @Shadow protected int miscTexRow;
    @Shadow protected int miscTexColumn;
    @Shadow protected float scale;
    @Shadow protected float red;
    @Shadow protected float green;
    @Shadow protected float blue;
    @Shadow protected float alpha;
    @Shadow protected TextureAtlasSprite sprite;

    private static final int[] Q = new int[28];

    @org.spongepowered.asm.mixin.Unique private int apex$lTick = -1;
    @org.spongepowered.asm.mixin.Unique private int apex$lX, apex$lY, apex$lZ, apex$lVal;

    @Override
    public void apex$prefillLight() {
        final Entity self = (Entity) (Object) this;
        final int bx = net.minecraft.util.math.MathHelper.floor(self.x);
        final int by = net.minecraft.util.math.MathHelper.floor(self.y + self.getEyeHeight());
        final int bz = net.minecraft.util.math.MathHelper.floor(self.z);
        this.apex$lVal = self.getLightLevel(1.0F);
        this.apex$lX = bx;
        this.apex$lY = by;
        this.apex$lZ = bz;
        this.apex$lTick = dev.apex.misc.ParticleEngine.tick;
    }

    @Inject(
            method =
                    "render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$quad(
            BufferBuilder bb,
            Entity view,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            CallbackInfo ci) {
        if (bb.getFormat() != com.mojang.blaze3d.vertex.DefaultVertexFormat.PARTICLE) {
            return;
        }
        final Entity self = (Entity) (Object) this;
        float u0 = this.miscTexRow / 16.0F, u1 = u0 + 0.0624375F;
        float v0 = this.miscTexColumn / 16.0F, v1 = v0 + 0.0624375F;
        final float p = 0.1F * this.scale;
        final TextureAtlasSprite sp = this.sprite;
        if (sp != null) {
            u0 = sp.getUMin();
            u1 = sp.getUMax();
            v0 = sp.getVMin();
            v1 = sp.getVMax();
        }
        final float q = (float) (self.prevX + (self.x - self.prevX) * f - Particle.currentX);
        final float r = (float) (self.prevY + (self.y - self.prevY) * f - Particle.currentY);
        final float s = (float) (self.prevZ + (self.z - self.prevZ) * f - Particle.currentZ);
        int light;
        {
            final int bx = net.minecraft.util.math.MathHelper.floor(self.x);
            final int by = net.minecraft.util.math.MathHelper.floor(self.y + self.getEyeHeight());
            final int bz = net.minecraft.util.math.MathHelper.floor(self.z);
            if (this.apex$lTick == dev.apex.misc.ParticleEngine.tick
                    && this.apex$lX == bx
                    && this.apex$lY == by
                    && this.apex$lZ == bz) {
                light = this.apex$lVal;
            } else {
                light = self.getLightLevel(f);
                this.apex$lTick = dev.apex.misc.ParticleEngine.tick;
                this.apex$lX = bx;
                this.apex$lY = by;
                this.apex$lZ = bz;
                this.apex$lVal = light;
            }
        }
        final int col =
                ((int) (this.alpha * 255.0F) & 255) << 24
                        | ((int) (this.blue * 255.0F) & 255) << 16
                        | ((int) (this.green * 255.0F) & 255) << 8
                        | ((int) (this.red * 255.0F) & 255);
        final int[] a = Q;
        final float gp = g * p, hp = h * p, ip = i * p, jp = j * p, kp = k * p;
        put(a, 0, q - gp - jp, r - hp, s - ip - kp, u1, v1, col, light);
        put(a, 7, q - gp + jp, r + hp, s - ip + kp, u1, v0, col, light);
        put(a, 14, q + gp + jp, r + hp, s + ip + kp, u0, v0, col, light);
        put(a, 21, q + gp - jp, r - hp, s + ip - kp, u0, v1, col, light);
        bb.vertices(a);
        ci.cancel();
    }

    private static void put(
            int[] a, int o, float x, float y, float z, float u, float v, int col, int light) {
        a[o] = Float.floatToRawIntBits(x);
        a[o + 1] = Float.floatToRawIntBits(y);
        a[o + 2] = Float.floatToRawIntBits(z);
        a[o + 3] = Float.floatToRawIntBits(u);
        a[o + 4] = Float.floatToRawIntBits(v);
        a[o + 5] = col;
        a[o + 6] = light;
    }
}
