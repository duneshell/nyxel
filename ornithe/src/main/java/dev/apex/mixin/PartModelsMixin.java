package dev.apex.mixin;

import net.minecraft.client.render.model.block.entity.EnchantingTableBookModel;
import net.minecraft.client.render.model.block.entity.EnderCrystalModel;
import net.minecraft.client.render.model.entity.EnderDragonModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
        value = {EnderCrystalModel.class, EnchantingTableBookModel.class, EnderDragonModel.class},
        priority = 500)
public abstract class PartModelsMixin {
    @Inject(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("HEAD"), require = 0)
    private void apex$enter(
            Entity e, float f, float g, float h, float i, float j, float k, CallbackInfo ci) {
        dev.apex.misc.EntityEngine.partsOn++;
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$leave(
            Entity e, float f, float g, float h, float i, float j, float k, CallbackInfo ci) {
        if (dev.apex.misc.EntityEngine.partsOn > 0) {
            dev.apex.misc.EntityEngine.partsOn--;
        }
    }
}
