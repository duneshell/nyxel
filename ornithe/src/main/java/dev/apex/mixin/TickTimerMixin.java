package dev.apex.mixin;

import dev.apex.misc.SmoothClock;
import net.minecraft.client.TickTimer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TickTimer.class)
public abstract class TickTimerMixin {
    @Inject(method = "advance()V", at = @At("TAIL"), require = 0)
    private void nyxel$frame(CallbackInfo ci) {
        dev.apex.misc.NetLerp.frame(this.ticksThisFrame, this.partialTick);
    }

    @Shadow private float tps;
    @Shadow private int ticksThisFrame;
    @Shadow private float partialTick;
    @Shadow private float tpsScale;
    @Shadow private float tickDelta;
    @Shadow private double timeSec;
    @Shadow private long lastTickTime;

    @Unique private double nyxel$acc;
    @Unique private boolean nyxel$init;

    @Inject(method = "advance()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void nyxel$advance(CallbackInfo ci) {
        if (!SmoothClock.on()) {
            this.nyxel$init = false;
            return;
        }
        final double t = SmoothClock.frameSeconds();
        if (!this.nyxel$init) {
            this.nyxel$init = true;
            this.timeSec = t;
            this.nyxel$acc = this.tickDelta;
        }
        if (Math.abs((float) this.nyxel$acc - this.tickDelta) > 1.0e-6f) {
            this.nyxel$acc = this.tickDelta;
        }
        double d = t - this.timeSec;
        this.timeSec = t;
        this.lastTickTime = 0L;
        if (d < 0.0) {
            d = 0.0;
        } else if (d > 1.0) {
            d = 1.0;
        }
        this.nyxel$acc += d * this.tpsScale * this.tps;
        int ticks = (int) this.nyxel$acc;
        this.nyxel$acc -= ticks;
        if (ticks > 10) {
            ticks = 10;
        }
        this.ticksThisFrame = ticks;
        this.tickDelta = (float) this.nyxel$acc;
        this.partialTick = (float) this.nyxel$acc;
        dev.apex.misc.NetLerp.frame(ticks, this.partialTick);
        ci.cancel();
    }
}
