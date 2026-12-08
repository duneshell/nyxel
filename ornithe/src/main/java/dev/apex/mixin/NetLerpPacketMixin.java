package dev.apex.mixin;

import dev.apex.misc.NetStamp;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityMoveS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTeleportS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({
    EntityMoveS2CPacket.class,
    EntityTeleportS2CPacket.class,
    EntityHeadAnglesS2CPacket.class,
    EntityAnimationS2CPacket.class
})
public abstract class NetLerpPacketMixin implements NetStamp {
    @Unique private long nyxel$stamp;
    @Unique private long nyxel$rawStamp;

    @Inject(method = "read(Lnet/minecraft/network/PacketByteBuf;)V", at = @At("TAIL"), require = 0)
    private void nyxel$read(PacketByteBuf buf, CallbackInfo ci) {
        this.nyxel$rawStamp = System.nanoTime();
        this.nyxel$stamp = dev.apex.misc.NetClock.align(this.nyxel$rawStamp);
    }

    @Override
    public long nyxel$at() {
        return this.nyxel$stamp;
    }

    @Override
    public long nyxel$raw() {
        return this.nyxel$rawStamp;
    }
}
