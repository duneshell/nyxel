package dev.apex.mixin;

import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Legion;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(WorldRenderer.class)
public abstract class MiningOverlayMixin {
    @Redirect(
            method =
                    "renderMiningProgress(Lcom/mojang/blaze3d/vertex/Tessellator;Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;F)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V"),
            require = 0)
    private void apex$legion(Tessellator t) {
        if (Legion.on() && Legion.dynamicMining(t.getBuilder())) {
            t.getBuilder().end();
            Legion.flush();
            return;
        }
        t.end();
    }
}
