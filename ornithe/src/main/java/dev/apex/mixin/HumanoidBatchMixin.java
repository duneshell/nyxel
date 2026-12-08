package dev.apex.mixin;

import dev.apex.model.ModelBatch;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HumanoidModel.class, priority = 2000)
public abstract class HumanoidBatchMixin {
    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$begin(
            Entity e, float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        ModelBatch.begin();
        if (dev.apex.model.Rig.render(
                (net.minecraft.client.render.model.entity.HumanoidModel) (Object) this,
                e,
                a,
                b,
                c,
                d,
                f,
                g)) {
            ModelBatch.end();
            ci.cancel();
        }
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("RETURN"))
    private void apex$end(
            Entity e, float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        ModelBatch.end();
    }
}
