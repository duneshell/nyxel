package dev.apex.mixin;

import dev.apex.cull.CullEngine;
import dev.apex.cull.Cullable;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void apex$cull(
            Entity entity,
            Culler camera,
            double x,
            double y,
            double z,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()
                && CullEngine.I.isActive()
                && ((Cullable) (Object) entity).apex$isCulled()) {
            cir.setReturnValue(false);
            return;
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;DDDFFZ)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$cart(
            Entity entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            boolean b,
            CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof net.minecraft.entity.vehicle.MinecartEntity)) {
            return;
        }
        final int r = dev.apex.misc.Tableau.beginCart(entity, x, y, z);
        if (r == dev.apex.misc.Tableau.REPLAYED) {
            cir.setReturnValue(true);
        } else if (r == dev.apex.misc.Tableau.CAPTURE) {
            apex$cartCapture = true;
        }
    }

    @org.spongepowered.asm.mixin.Unique private static boolean apex$cartCapture;

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;DDDFFZ)Z",
            at = @At("RETURN"),
            require = 0)
    private void apex$cartEnd(
            Entity entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            boolean b,
            CallbackInfoReturnable<Boolean> cir) {
        if (apex$cartCapture) {
            apex$cartCapture = false;
            dev.apex.misc.Tableau.finishCapture();
        }
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFFZ)Z", at = @At("HEAD"), require = 0)
    private void apex$firstBegin(
            Entity entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            boolean b,
            CallbackInfoReturnable<Boolean> cir) {
        dev.apex.misc.FirstSight.drawBegin(entity);
    }

    @org.spongepowered.asm.mixin.Unique private static boolean apex$holo;

    @Inject(method = "render(Lnet/minecraft/entity/Entity;FZ)Z", at = @At("HEAD"), require = 0)
    private void apex$holoBegin(
            Entity entity, float tickDelta, boolean b, CallbackInfoReturnable<Boolean> cir) {
        apex$holo = dev.apex.misc.Tableau.hologram(entity);
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;FZ)Z", at = @At("RETURN"), require = 0)
    private void apex$holoEnd(
            Entity entity, float tickDelta, boolean b, CallbackInfoReturnable<Boolean> cir) {
        apex$holo = false;
    }

    @Redirect(
            method = "render(Lnet/minecraft/entity/Entity;FZ)Z",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GLX;multiTexCoord2f(IFF)V"))
    private static void apex$holoLight(int unit, float u, float v) {
        if (!apex$holo
                && (unit != 33985
                        || dev.apex.misc.LegionState.lu != u
                        || dev.apex.misc.LegionState.lv != v)) {
            com.mojang.blaze3d.platform.GLX.multiTexCoord2f(unit, u, v);
        }
    }

    @Redirect(
            method = "render(Lnet/minecraft/entity/Entity;FZ)Z",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GlStateManager;color4f(FFFF)V"))
    private static void apex$holoColor(float r, float g, float b, float a) {
        if (!apex$holo) {
            com.mojang.blaze3d.platform.GlStateManager.color4f(r, g, b, a);
        }
    }
}
