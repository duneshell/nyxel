package dev.apex.mixin;

import dev.apex.Apex;
import dev.apex.misc.ChunkDigest;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.s2c.play.WorldChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunksS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ChunkDigestHandlerMixin {
    @Shadow private ClientWorld world;

    @Inject(
            method =
                    "handleWorldChunk(Lnet/minecraft/network/packet/s2c/play/WorldChunkS2CPacket;)V",
            at = @At("HEAD"),
            require = 0)
    private void apex$digestOne(WorldChunkS2CPacket packet, CallbackInfo ci) {
        final Thread game = Apex.clientThread;
        if ((game == null) || Thread.currentThread() == game) {
            return;
        }
        final ClientWorld w = this.world;
        if (w != null && packet.isFull()) {
            ChunkDigest.submit(
                    w,
                    packet.getChunkX(),
                    packet.getChunkZ(),
                    packet.getChunkData(),
                    packet.getSections());
        }
    }

    @Inject(
            method =
                    "handleWorldChunks(Lnet/minecraft/network/packet/s2c/play/WorldChunksS2CPacket;)V",
            at = @At("HEAD"),
            require = 0)
    private void apex$digestMany(WorldChunksS2CPacket packet, CallbackInfo ci) {
        final Thread game = Apex.clientThread;
        if ((game == null) || Thread.currentThread() == game) {
            return;
        }
        final ClientWorld w = this.world;
        if (w == null) {
            return;
        }
        final int n = packet.getChunkCount();
        for (int i = 0; i < n; i++) {
            ChunkDigest.submit(
                    w,
                    packet.getChunkX(i),
                    packet.getChunkZ(i),
                    packet.getData(i),
                    packet.getSections(i));
        }
    }
}
