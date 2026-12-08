package dev.apex.mixin;

import dev.apex.misc.FastLayers;
import net.minecraft.client.render.HeldItemRenderer;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HeldItemRenderer.class, priority = 2000)
public abstract class HeldItemCacheMixin {
    private static final String RENDER =
            "render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/block/ModelTransformations$Type;)V";

    @Inject(method = RENDER, at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$heldBegin(
            LivingEntity e, ItemStack s, ModelTransformations.Type type, CallbackInfo ci) {
        if (FastLayers.heldBegin(e, s, type)) {
            ci.cancel();
        }
    }

    @Inject(method = RENDER, at = @At("RETURN"), require = 0)
    private void apex$heldEnd(
            LivingEntity e, ItemStack s, ModelTransformations.Type type, CallbackInfo ci) {
        FastLayers.heldEnd();
    }
}
