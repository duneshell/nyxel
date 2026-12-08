package dev.apex.mixin;

import dev.apex.mc.Planes;
import net.minecraft.client.render.FrustumCuller;
import net.minecraft.client.render.FrustumData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FrustumCuller.class)
public abstract class FrustumTestMixin {
    @Shadow @Final private FrustumData frustum;
    @Shadow private double x, y, z;

    @Overwrite
    public boolean isVisible(
            double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (Double.isInfinite(minX)
                || Double.isInfinite(minY)
                || Double.isInfinite(minZ)
                || Double.isInfinite(maxX)
                || Double.isInfinite(maxY)
                || Double.isInfinite(maxZ)) {
            return true;
        }
        return ((Planes.Holder) this.frustum)
                .apex$planes()
                .test(
                        (float) (minX - this.x),
                        (float) (minY - this.y),
                        (float) (minZ - this.z),
                        (float) (maxX - this.x),
                        (float) (maxY - this.y),
                        (float) (maxZ - this.z));
    }
}
