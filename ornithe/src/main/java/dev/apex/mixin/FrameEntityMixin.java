package dev.apex.mixin;

import dev.apex.misc.NetLerp;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EntityRenderDispatcher.class)
public abstract class FrameEntityMixin {
    private static double nyxel$snap(Entity e, int i) {
        if (e instanceof net.minecraft.entity.living.LivingEntity) {
            return 0.0;
        }
        final double[] o = dev.apex.misc.Snap.offset(e);
        return o == null ? 0.0 : o[i];
    }

    private static final String INNER =
            "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;render(Lnet/minecraft/entity/Entity;DDDFFZ)Z";
    private static final String OUTER = "render(Lnet/minecraft/entity/Entity;FZ)Z";

    @ModifyArg(method = OUTER, index = 1, require = 0, at = @At(value = "INVOKE", target = INNER))
    private double nyxel$x(Entity e, double x, double y, double z, float yaw, float t, boolean b) {
        return x + NetLerp.dx(e, t) + nyxel$snap(e, 0);
    }

    @ModifyArg(method = OUTER, index = 2, require = 0, at = @At(value = "INVOKE", target = INNER))
    private double nyxel$y(Entity e, double x, double y, double z, float yaw, float t, boolean b) {
        return y + NetLerp.dy(e, t) + nyxel$snap(e, 1);
    }

    @ModifyArg(method = OUTER, index = 3, require = 0, at = @At(value = "INVOKE", target = INNER))
    private double nyxel$z(Entity e, double x, double y, double z, float yaw, float t, boolean b) {
        return z + NetLerp.dz(e, t) + nyxel$snap(e, 2);
    }
}
