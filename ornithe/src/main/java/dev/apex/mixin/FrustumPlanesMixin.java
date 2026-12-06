package dev.apex.mixin;

import dev.apex.mc.Planes;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.FrustumData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Frustum.class)
public abstract class FrustumPlanesMixin extends FrustumData implements Planes.Holder {
    @Unique
    private final Planes apex$planes = new Planes();

    @Inject(method = "compute", at = @At("RETURN"))
    private void apex$planes(CallbackInfo ci) {
        this.apex$planes.set(this.projectionMatrix, this.modelMatrix);
        dev.apex.misc.FrameHold.camera(this.projectionMatrix, this.modelMatrix);
    }

    @Override
    public Planes apex$planes() {
        return this.apex$planes;
    }
}
