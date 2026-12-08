package dev.apex.mixin;

import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityHeadAnglesS2CPacket.class)
public interface EntityHeadPacketAccessor {
    @Accessor("id")
    int nyxel$id();

    @Accessor("headYaw")
    byte nyxel$headYaw();
}
