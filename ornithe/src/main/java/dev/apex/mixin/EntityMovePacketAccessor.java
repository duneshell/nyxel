package dev.apex.mixin;

import net.minecraft.network.packet.s2c.play.EntityMoveS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityMoveS2CPacket.class)
public interface EntityMovePacketAccessor {
    @Accessor("id")
    int nyxel$id();

    @Accessor("dx")
    byte nyxel$dx();

    @Accessor("dy")
    byte nyxel$dy();

    @Accessor("dz")
    byte nyxel$dz();

    @Accessor("yaw")
    byte nyxel$yaw();

    @Accessor("hasAngles")
    boolean nyxel$hasAngles();
}
