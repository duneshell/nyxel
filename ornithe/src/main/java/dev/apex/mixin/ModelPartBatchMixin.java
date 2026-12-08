package dev.apex.mixin;

import dev.apex.model.ModelBatch;
import net.minecraft.client.render.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ModelPart.class, priority = 2000)
public abstract class ModelPartBatchMixin {
    @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true)
    private void apex$batch(float f, CallbackInfo ci) {
        if (dev.apex.misc.EntityEngine.partsOn > 0
                && !dev.apex.misc.Tableau.capturing
                && dev.apex.misc.EntityEngine.partQueue(this, f)) {
            ci.cancel();
            return;
        }
        if (dev.apex.misc.Tableau.capturing) {
            if (dev.apex.misc.EntityEngine.partQueue(this, f)) {
                ci.cancel();
                return;
            }
            if (dev.apex.misc.Tableau.shadowCapturing) {
                dev.apex.misc.HitchShadow.recordPart((ModelPart) (Object) this, f);
            } else {
                dev.apex.misc.Tableau.capMiss++;
            }
        }
        if (ModelBatch.active()) {
            ModelBatch.part((ModelPart) (Object) this, f);
            ci.cancel();
        }
    }
}
