package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apex.misc.NetLerp;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class HeadYawMixin {
    @WrapOperation(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/entity/LivingEntityRenderer;getRotatedAngle(FFF)F",
                            ordinal = 1))
    private float nyxel$head(
            LivingEntityRenderer<?> self,
            float prev,
            float cur,
            float t,
            Operation<Float> op,
            @Local(argsOnly = true) LivingEntity e) {
        return NetLerp.headYaw(e, op.call(self, prev, cur, t));
    }
}
