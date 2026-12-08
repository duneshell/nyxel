package dev.apex.mixin;

import net.minecraft.network.packet.s2c.play.EntityTeleportS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityTeleportS2CPacket.class)
public interface EntityTeleportPacketAccessor {
    @Accessor("id")
    int nyxel$id();

    @Accessor("x")
    int nyxel$x();

    @Accessor("y")
    int nyxel$y();

    @Accessor("z")
    int nyxel$z();

    @Accessor("yaw")
    byte nyxel$yaw();
}
