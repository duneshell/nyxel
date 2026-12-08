package dev.apex.mixin;

import dev.apex.ApexConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.living.ArmorStandEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Shadow
    protected boolean solidRender;

    @Shadow
    public abstract void renderNameTag(LivingEntity e, double x, double y, double z);

    @Inject(method = "render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V", at = @At("HEAD"), cancellable = true)
    private void apex$hologram(LivingEntity e, double x, double y, double z, float yaw, float pt, CallbackInfo ci) {
        if ((!(e instanceof ArmorStandEntity)) || this.solidRender || !e.isInvisible()) {
            return;
        }
        if (e.getStackInHand() != null || e.getArmor(0) != null || e.getArmor(1) != null || e.getArmor(2) != null
                || e.getArmor(3) != null || !e.isInvisibleTo(Minecraft.getInstance().player)) {
            return;
        }
        this.renderNameTag(e, x, y, z);
        ci.cancel();
    }

    @Shadow
    public abstract void render(LivingEntity e, double x, double y, double z, float yaw, float pt);

    @Inject(method = "renderLayers", at = @At("HEAD"), cancellable = true)
    private void apex$lod(LivingEntity e, float f1, float f2, float f3, float f4, float f5, float f6, float f7,
                          CallbackInfo ci) {
        if (e instanceof PlayerEntity && e != Minecraft.getInstance().getCamera()) {
            if (dev.apex.misc.StillCache.layers(e, f1, f2, f4, f5)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "renderLayers", at = @At("RETURN"), require = 0)
    private void apex$lodEnd(LivingEntity e, float f1, float f2, float f3, float f4, float f5, float f6, float f7,
                             CallbackInfo ci) {
        dev.apex.misc.StillCache.endLayers();
    }

    @Shadow
    protected net.minecraft.client.render.model.Model model;

    @Shadow
    protected java.util.List<net.minecraft.client.render.entity.layer.EntityRenderLayer<LivingEntity>> layers;

    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$crowd(LivingEntity e, float f, float g, float h, float i, float j, float k, CallbackInfo ci) {
        if ((!(e instanceof PlayerEntity)) || e.isInvisible()
                || !(this.model instanceof net.minecraft.client.render.model.entity.PlayerModel)
                ) {
            return;
        }
        if (dev.apex.misc.NpcCheck.isStill(e)) {
            if (!((EntityRendererBind) (Object) this).apex$bindTexture(e)) {
                ci.cancel();
                return;
            }
            if (dev.apex.misc.NpcPose.draw((net.minecraft.client.render.model.entity.PlayerModel) this.model, e, f, g, i, j, k)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V", at = @At("HEAD"),
            cancellable = true, require = 0)
    private void apex$labelBegin(LivingEntity e, double x, double y, double z, CallbackInfo ci) {
        if (dev.apex.misc.Tableau.inside) {
            ci.cancel();
            return;
        }
        dev.apex.misc.NameCache.inLabel = true;
    }

    @Inject(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V", at = @At("RETURN"), require = 0)
    private void apex$labelEnd(LivingEntity e, double x, double y, double z, CallbackInfo ci) {
        dev.apex.misc.NameCache.inLabel = false;
    }
}
