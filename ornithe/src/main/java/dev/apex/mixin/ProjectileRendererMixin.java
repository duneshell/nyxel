package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.Props;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.ProjectileRenderer;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ProjectileRenderer.class, priority = 2000)
public abstract class ProjectileRendererMixin<T extends Entity> extends EntityRenderer<T> {
    @Shadow @Final private ItemRenderer itemRenderer;

    protected ProjectileRendererMixin(EntityRenderDispatcher d) {
        super(d);
    }

    @Shadow
    public abstract ItemStack asItem(T entity);

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$projectile(
            T entity, double d, double e, double f, float g, float h, CallbackInfo ci) {
        final ItemStack st = this.asItem(entity);
        final Item item = st == null ? null : st.getItem();
        if (item == null || st.hasEnchantmentGlint()) {
            return;
        }
        ci.cancel();
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) e, (float) f);
        GlStateManager.enableRescaleNormal();
        GlStateManager.scalef(0.5F, 0.5F, 0.5F);
        GlStateManager.rotatef(-this.dispatcher.cameraYaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotatef(this.dispatcher.cameraPitch, 1.0F, 0.0F, 0.0F);
        this.bindTexture(TextureAtlas.BLOCKS_LOCATION);
        final long key =
                Props.key(
                        2,
                        ((long) Item.getId(item) * 1000003L + st.getMetadata()) * 1000003L
                                + item.getDisplayColor(st, 0));
        if (!Props.replay(key)) {
            this.itemRenderer.renderHeldItem(st, ModelTransformations.Type.GROUND);
            Props.done();
        }
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.render(entity, d, e, f, g, h);
    }
}
