package dev.apex.mixin;

import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Legion;
import net.minecraft.client.render.entity.MobRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MobRenderer.class)
public abstract class LeashStripMixin {
    @Redirect(
            method = "renderRiders(Lnet/minecraft/entity/living/mob/MobEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 0),
            require = 0)
    private void apex$first(Tessellator t) {
        if (Legion.on() && Legion.dynamicStrip(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }

    @Redirect(
            method = "renderRiders(Lnet/minecraft/entity/living/mob/MobEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 1),
            require = 0)
    private void apex$second(Tessellator t) {
        if (Legion.on() && Legion.dynamicStrip(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }
}
