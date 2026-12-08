package dev.apex.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apex.misc.ExplosionBatch;
import net.minecraft.client.entity.particle.LargeExplosionParticle;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LargeExplosionParticle.class, priority = 2000)
public abstract class ExplosionBatchMixin extends Particle {
    @Shadow @Final private static Identifier EXPLOSION_LOCATION;
    @Shadow @Final private static VertexFormat VERTEX_FORMAT;
    @Shadow private int age;
    @Shadow private int maxAge;
    @Shadow private TextureManager textureManager;
    @Shadow private float scaleFactor;

    protected ExplosionBatchMixin(
            World world, double d, double e, double f, double g, double h, double i) {
        super(world, d, e, f, g, h, i);
    }

    @Inject(
            method =
                    "render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$batch(
            BufferBuilder bb,
            Entity view,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            CallbackInfo ci) {
        ci.cancel();
        final int l = (int) ((this.age + f) * 15.0F / this.maxAge);
        if (l > 15) {
            return;
        }
        final float m = l % 4 / 4.0F;
        final float n = m + 0.24975F;
        final float o = l / 4 / 4.0F;
        final float p = o + 0.24975F;
        final float q = 2.0F * this.scaleFactor;
        final float r = (float) (this.prevX + (this.x - this.prevX) * f - currentX);
        final float s = (float) (this.prevY + (this.y - this.prevY) * f - currentY);
        final float t = (float) (this.prevZ + (this.z - this.prevZ) * f - currentZ);
        ExplosionBatch.add(
                VERTEX_FORMAT,
                EXPLOSION_LOCATION,
                this.textureManager,
                r - g * q - j * q,
                s - h * q,
                t - i * q - k * q,
                r - g * q + j * q,
                s + h * q,
                t - i * q + k * q,
                r + g * q + j * q,
                s + h * q,
                t + i * q + k * q,
                r + g * q - j * q,
                s - h * q,
                t + i * q - k * q,
                m,
                n,
                o,
                p,
                this.red,
                this.green,
                this.blue);
    }
}
