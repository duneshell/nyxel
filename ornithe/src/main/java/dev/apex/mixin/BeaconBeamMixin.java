package dev.apex.mixin;

import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Legion;
import net.minecraft.client.render.block.entity.BeaconRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BeaconRenderer.class)
public abstract class BeaconBeamMixin {
    @Redirect(
            method = "render(Lnet/minecraft/block/entity/BeaconBlockEntity;DDDFI)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 0),
            require = 0)
    private void apex$inner(Tessellator t) {
        if (Legion.on() && Legion.dynamicQuads(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }

    @Redirect(
            method = "render(Lnet/minecraft/block/entity/BeaconBlockEntity;DDDFI)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 1),
            require = 0)
    private void apex$outer(Tessellator t) {
        if (Legion.on() && Legion.dynamicQuads(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }
}
