package dev.apex.mixin;

import net.minecraft.network.packet.s2c.play.EntityEventS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityEventS2CPacket.class)
public interface EntityEventPacketAccessor {
    @Accessor("id")
    int nyxel$id();
}
