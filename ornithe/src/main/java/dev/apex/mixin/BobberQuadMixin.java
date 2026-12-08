package dev.apex.mixin;

import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Legion;
import net.minecraft.client.render.entity.FishingBobberRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FishingBobberRenderer.class)
public abstract class BobberQuadMixin {
    private static int[] apex$mesh;

    @Redirect(
            method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 0),
            require = 0)
    private void apex$legion(Tessellator t) {
        if (Legion.on()) {
            if (apex$mesh == null) {
                apex$mesh =
                        Legion.quadMesh(
                                new float[] {
                                    -0.5F, -0.5F, 0, 0.0625F, 0.1875F, 0, 1, 0,
                                    0.5F, -0.5F, 0, 0.125F, 0.1875F, 0, 1, 0,
                                    0.5F, 0.5F, 0, 0.125F, 0.125F, 0, 1, 0,
                                    -0.5F, 0.5F, 0, 0.0625F, 0.125F, 0, 1, 0
                                });
            }
            if (Legion.meshQueue(apex$mesh, -1)) {
                t.getBuilder().end();
                return;
            }
        }
        t.end();
    }

    @Redirect(
            method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 1),
            require = 0)
    private void apex$line(Tessellator t) {
        if (Legion.on() && Legion.dynamicLines(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }
}
