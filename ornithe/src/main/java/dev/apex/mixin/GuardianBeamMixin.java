package dev.apex.mixin;

import com.mojang.blaze3d.vertex.Tessellator;
import dev.apex.misc.Legion;
import net.minecraft.client.render.entity.GuardianRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuardianRenderer.class)
public abstract class GuardianBeamMixin {
    @Redirect(
            method = "render(Lnet/minecraft/entity/living/mob/hostile/GuardianEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V",
                            ordinal = 0),
            require = 0)
    private void apex$legion(Tessellator t) {
        if (Legion.on() && Legion.dynamicQuads(t.getBuilder())) {
            t.getBuilder().end();
            return;
        }
        t.end();
    }
}
