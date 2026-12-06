package dev.apex.mixin;

import net.minecraft.client.render.FrustumCuller;
import net.minecraft.client.render.FrustumData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FrustumCuller.class)
public interface FrustumCullerAccessor {
    @Accessor("frustum")
    FrustumData apex$frustum();

    @Accessor("x")
    double apex$x();

    @Accessor("y")
    double apex$y();

    @Accessor("z")
    double apex$z();
}
