package dev.apex.mixin;

import java.util.List;
import net.minecraft.client.entity.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ParticleManager.class)
public interface ParticleListAccessor {
    @Accessor("particles")
    List<?>[][] apex$particles();

    @Accessor("emitters")
    List<?> apex$emitters();
}
