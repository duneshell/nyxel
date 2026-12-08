package dev.apex.mixin;

import dev.apex.cull.Cullable;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.entity.particle.Particle;

@Mixin(Entity.class)
public abstract class EntityMixin implements Cullable {
    @Unique
    private volatile boolean apex$culled;
    @Unique
    private int apex$hidden;
    @Unique
    private int apex$lightTick = -1;
    @Unique
    private int apex$light;
    @Unique
    private int apex$bx, apex$by, apex$bz, apex$nbx, apex$nby, apex$nbz;

    @org.spongepowered.asm.mixin.Shadow
    public double x;
    @org.spongepowered.asm.mixin.Shadow
    public double y;
    @org.spongepowered.asm.mixin.Shadow
    public double z;

    @org.spongepowered.asm.mixin.Shadow
    public abstract float getEyeHeight();

    @Inject(method = "getLightLevel(F)I", at = @At("HEAD"), cancellable = true)
    private void apex$lightCached(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof Particle) {
            if (this.apex$lightTick == dev.apex.Apex.tick) {
                cir.setReturnValue(this.apex$light);
            }
            return;
        }
        final int bx = net.minecraft.util.math.MathHelper.floor(this.x);
        final int by = net.minecraft.util.math.MathHelper.floor(this.y + this.getEyeHeight());
        final int bz = net.minecraft.util.math.MathHelper.floor(this.z);
        this.apex$nbx = bx;
        this.apex$nby = by;
        this.apex$nbz = bz;
        final int age = dev.apex.Apex.tick - this.apex$lightTick;
        if (this.apex$lightTick >= 0 && age >= 0 && age < 4 && bx == this.apex$bx && by == this.apex$by
                && bz == this.apex$bz) {
            cir.setReturnValue(this.apex$light);
        }
    }

    @Inject(method = "getLightLevel(F)I", at = @At("RETURN"))
    private void apex$lightStore(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        this.apex$light = cir.getReturnValue();
        this.apex$lightTick = dev.apex.Apex.tick;
        this.apex$bx = this.apex$nbx;
        this.apex$by = this.apex$nby;
        this.apex$bz = this.apex$nbz;
    }

    @Unique
    private double apex$tx, apex$ty, apex$tz;
    @Unique
    private int apex$tt = -1;

    @Override
    public void apex$tested(double camX, double camY, double camZ, int tick) {
        this.apex$tx = camX;
        this.apex$ty = camY;
        this.apex$tz = camZ;
        this.apex$tt = tick;
    }

    @Override
    public boolean apex$isCulled() {
        final dev.apex.cull.CullEngine c = dev.apex.cull.CullEngine.I;
        return this.apex$culled && dev.apex.cull.CullTrust.same(this.apex$tx, this.apex$ty, this.apex$tz, this.apex$tt,
                c.camX(), c.camY(), c.camZ(), dev.apex.Apex.tick);
    }

    @Override
    public void apex$setCulled(boolean culled) {
        this.apex$culled = culled;
    }

    @Override
    public int apex$hiddenPasses() {
        return this.apex$hidden;
    }

    @Override
    public void apex$setHiddenPasses(int n) {
        this.apex$hidden = n;
    }
}
