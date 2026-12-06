package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.entity.data.DataTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(DataTracker.class)
public abstract class DataTrackerMixin {
    @Unique
    private int apex$mask;
    @Unique
    private byte[] apex$vals;

    @Inject(method = "getByte(I)B", at = @At("HEAD"), cancellable = true)
    private void apex$getByte(int id, CallbackInfoReturnable<Byte> cir) {
        if (id >= 0 && id < 32 && (this.apex$mask & (1 << id)) != 0) {
            cir.setReturnValue(this.apex$vals[id]);
        }
    }

    @Inject(method = "getByte(I)B", at = @At("RETURN"))
    private void apex$remember(int id, CallbackInfoReturnable<Byte> cir) {
        if ((id >= 0 && id < 32) && cir.getReturnValue() != null) {
            if (this.apex$vals == null) {
                this.apex$vals = new byte[32];
            }
            this.apex$vals[id] = cir.getReturnValue();
            this.apex$mask |= 1 << id;
        }
    }

    @Unique
    private int apex$fmask;
    @Unique
    private float[] apex$fvals;
    @Unique
    private int apex$imask;
    @Unique
    private int[] apex$ivals;

    @Inject(method = "getFloat(I)F", at = @At("HEAD"), cancellable = true)
    private void apex$getFloat(int id, CallbackInfoReturnable<Float> cir) {
        if (id >= 0 && id < 32 && (this.apex$fmask & (1 << id)) != 0) {
            cir.setReturnValue(this.apex$fvals[id]);
        }
    }

    @Inject(method = "getFloat(I)F", at = @At("RETURN"))
    private void apex$rememberFloat(int id, CallbackInfoReturnable<Float> cir) {
        if ((id >= 0 && id < 32) && cir.getReturnValue() != null) {
            if (this.apex$fvals == null) {
                this.apex$fvals = new float[32];
            }
            this.apex$fvals[id] = cir.getReturnValue();
            this.apex$fmask |= 1 << id;
        }
    }

    @Inject(method = "getInt(I)I", at = @At("HEAD"), cancellable = true)
    private void apex$getInt(int id, CallbackInfoReturnable<Integer> cir) {
        if (id >= 0 && id < 32 && (this.apex$imask & (1 << id)) != 0) {
            cir.setReturnValue(this.apex$ivals[id]);
        }
    }

    @Inject(method = "getInt(I)I", at = @At("RETURN"))
    private void apex$rememberInt(int id, CallbackInfoReturnable<Integer> cir) {
        if ((id >= 0 && id < 32) && cir.getReturnValue() != null) {
            if (this.apex$ivals == null) {
                this.apex$ivals = new int[32];
            }
            this.apex$ivals[id] = cir.getReturnValue();
            this.apex$imask |= 1 << id;
        }
    }

    @Inject(method = "update(ILjava/lang/Object;)V", at = @At("HEAD"))
    private void apex$forgetOne(int id, Object value, CallbackInfo ci) {
        this.apex$mask = 0;
        this.apex$fmask = 0;
        this.apex$imask = 0;
    }

    @Inject(method = "update(Ljava/util/List;)V", at = @At("HEAD"))
    private void apex$forgetList(List<?> list, CallbackInfo ci) {
        this.apex$mask = 0;
        this.apex$fmask = 0;
        this.apex$imask = 0;
    }

    @Inject(method = "add(II)V", at = @At("HEAD"))
    private void apex$forgetAdd(int type, int id, CallbackInfo ci) {
        this.apex$mask = 0;
        this.apex$fmask = 0;
        this.apex$imask = 0;
    }

    @Inject(method = "put(ILjava/lang/Object;)V", at = @At("HEAD"))
    private void apex$forgetPut(int id, Object value, CallbackInfo ci) {
        this.apex$mask = 0;
        this.apex$fmask = 0;
        this.apex$imask = 0;
    }
}
