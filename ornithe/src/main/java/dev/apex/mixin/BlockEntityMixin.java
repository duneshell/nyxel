package dev.apex.mixin;

import dev.apex.cull.Cullable;
import net.minecraft.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin implements Cullable, dev.apex.cull.BeLight {
    @Unique private volatile boolean apex$culled;
    @Unique private int apex$hidden;

    @Unique private double apex$tx, apex$ty, apex$tz;
    @Unique private int apex$tt = -1;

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
        return this.apex$culled
                && dev.apex.cull.CullTrust.within(
                        this.apex$tx,
                        this.apex$ty,
                        this.apex$tz,
                        this.apex$tt,
                        c.camX(),
                        c.camY(),
                        c.camZ(),
                        dev.apex.Apex.tick,
                        0.0);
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

    @Unique private int apex$lightStamp = -1;
    @Unique private int apex$lightValue;

    @Override
    public int apex$lightStamp() {
        return this.apex$lightStamp;
    }

    @Override
    public int apex$lightValue() {
        return this.apex$lightValue;
    }

    @Override
    public void apex$setLight(int stamp, int value) {
        this.apex$lightStamp = stamp;
        this.apex$lightValue = value;
    }
}
