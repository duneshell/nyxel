package dev.apex.mixin;

import net.minecraft.client.entity.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface ParticleShadowAccessor {
    @Accessor("gravity")
    float nyxel$gravity();

    @Accessor("lifetime")
    int nyxel$lifetime();

    @Accessor("age")
    int nyxel$age();
}
