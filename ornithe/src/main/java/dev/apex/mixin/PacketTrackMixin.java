package dev.apex.mixin;

import dev.apex.misc.PacketTrack;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityHeadAnglesS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityMoveS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTeleportS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class PacketTrackMixin {
    @Inject(method = "handleEntityMove", at = @At("HEAD"), require = 0)
    private void nyxel$move(EntityMoveS2CPacket p, CallbackInfo ci) {
        dev.apex.misc.NetLerp.pending =
                net.minecraft.client.Minecraft.getInstance().isOnSameThread()
                        ? ((dev.apex.misc.NetStamp) p).nyxel$raw()
                        : 0L;
        dev.apex.misc.NetLerp.pendingGround = p.getOnGround();
        final EntityMovePacketAccessor a = (EntityMovePacketAccessor) p;
        PacketTrack.move(
                a.nyxel$id(),
                a.nyxel$dx(),
                a.nyxel$dy(),
                a.nyxel$dz(),
                a.nyxel$hasAngles(),
                a.nyxel$yaw());
    }

    @Inject(method = "handleEntityTeleport", at = @At("HEAD"), require = 0)
    private void nyxel$teleport(EntityTeleportS2CPacket p, CallbackInfo ci) {
        dev.apex.misc.NetLerp.pending =
                net.minecraft.client.Minecraft.getInstance().isOnSameThread()
                        ? ((dev.apex.misc.NetStamp) p).nyxel$raw()
                        : 0L;
        dev.apex.misc.NetLerp.pendingGround = p.getOnGround();
        final EntityTeleportPacketAccessor a = (EntityTeleportPacketAccessor) p;
        PacketTrack.teleport(a.nyxel$id(), a.nyxel$x(), a.nyxel$y(), a.nyxel$z(), a.nyxel$yaw());
    }

    @Inject(method = "handleEntityAnimation", at = @At("HEAD"), require = 0)
    private void nyxel$anim(
            net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket p, CallbackInfo ci) {
        if (p.getAction() == 0 && net.minecraft.client.Minecraft.getInstance().isOnSameThread()) {
            dev.apex.misc.NetLerp.pendingSwing = ((dev.apex.misc.NetStamp) p).nyxel$at();
            dev.apex.misc.NetLerp.swing(p.getId());
        }
        if (p.getAction() == 1 && net.minecraft.client.Minecraft.getInstance().isOnSameThread()) {
            dev.apex.misc.HitReg.hurt(p.getId());
        }
        PacketTrack.animation(p.getId(), p.getAction());
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"), require = 0)
    private void nyxel$event(
            net.minecraft.network.packet.s2c.play.EntityEventS2CPacket p, CallbackInfo ci) {
        if (p.getEvent() == 2 && net.minecraft.client.Minecraft.getInstance().isOnSameThread()) {
            final int id = ((EntityEventPacketAccessor) p).nyxel$id();
            dev.apex.misc.HitReg.hurt(id);
            PacketTrack.event(id, p.getEvent());
            return;
        }
        PacketTrack.event(((EntityEventPacketAccessor) p).nyxel$id(), p.getEvent());
    }

    @Inject(method = "handleEntityData", at = @At("HEAD"), require = 0)
    private void nyxel$data(
            net.minecraft.network.packet.s2c.play.EntityDataS2CPacket p, CallbackInfo ci) {
        PacketTrack.data(p.getId(), p.getDataEntries());
    }

    @Inject(method = "handleRemoveEntities", at = @At("HEAD"), require = 0)
    private void nyxel$removed(
            net.minecraft.network.packet.s2c.play.RemoveEntitiesS2CPacket p, CallbackInfo ci) {
        PacketTrack.removed(p.getIds());
    }

    @Inject(method = "handleBlockUpdate", at = @At("HEAD"), require = 0)
    private void nyxel$block(
            net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket p, CallbackInfo ci) {
        PacketTrack.block(p.getPos(), p.getBlockState());
    }

    @Inject(method = "handleBlocksUpdate", at = @At("HEAD"), require = 0)
    private void nyxel$blocks(
            net.minecraft.network.packet.s2c.play.BlocksUpdateS2CPacket p, CallbackInfo ci) {
        final net.minecraft.network.packet.s2c.play.BlocksUpdateS2CPacket.BlockUpdate[] u =
                p.getUpdates();
        if (u != null) {
            for (net.minecraft.network.packet.s2c.play.BlocksUpdateS2CPacket.BlockUpdate b : u) {
                PacketTrack.block(b.getBlockPos(), b.getBlockState());
            }
        }
    }

    @Inject(method = "handleBlockEvent", at = @At("HEAD"), require = 0)
    private void nyxel$blockEvent(
            net.minecraft.network.packet.s2c.play.BlockEventS2CPacket p, CallbackInfo ci) {
        PacketTrack.blockEvent(p.getPos(), p.getType(), p.getData());
    }

    @Inject(method = "handleChatMessage", at = @At("HEAD"), require = 0)
    private void nyxel$chat(
            net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket p, CallbackInfo ci) {
        try {
            PacketTrack.chat(
                    p.getMessage() == null ? null : p.getMessage().getFormattedString(),
                    p.getType());
        } catch (Throwable ignored) {
        }
    }

    @Inject(method = "handleTitles", at = @At("HEAD"), require = 0)
    private void nyxel$titles(
            net.minecraft.network.packet.s2c.play.TitlesS2CPacket p, CallbackInfo ci) {
        try {
            final int kind = p.getType() == null ? -1 : p.getType().ordinal();
            PacketTrack.title(
                    kind,
                    p.getText() == null ? null : p.getText().getFormattedString(),
                    p.getFadeIn(),
                    p.getDuration(),
                    p.getFadeOut());
        } catch (Throwable ignored) {
        }
    }

    @Inject(method = "handleEntityHeadAngles", at = @At("HEAD"), require = 0)
    private void nyxel$head(EntityHeadAnglesS2CPacket p, CallbackInfo ci) {
        if (net.minecraft.client.Minecraft.getInstance().isOnSameThread()) {
            dev.apex.misc.NetLerp.pendingHead = true;
            dev.apex.misc.NetLerp.pendingHeadAt = ((dev.apex.misc.NetStamp) p).nyxel$raw();
        }
        final EntityHeadPacketAccessor a = (EntityHeadPacketAccessor) p;
        PacketTrack.head(a.nyxel$id(), a.nyxel$headYaw());
    }

    @Inject(method = "handleEntityHeadAngles", at = @At("TAIL"), require = 0)
    private void nyxel$headDone(EntityHeadAnglesS2CPacket p, CallbackInfo ci) {
        dev.apex.misc.NetLerp.pendingHead = false;
    }
}
