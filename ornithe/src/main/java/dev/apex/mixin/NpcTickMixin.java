package dev.apex.mixin;

import dev.apex.misc.NpcCheck;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(World.class)
public abstract class NpcTickMixin {
    private static final byte[] apex$count = new byte[1024];
    private static final byte[] apex$unseen = new byte[1024];

    @Inject(
            method = "updateEntity(Lnet/minecraft/entity/Entity;Z)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$npc(Entity e, boolean force, CallbackInfo ci) {
        if (force
                && e instanceof net.minecraft.entity.living.ArmorStandEntity
                && e.time >= 40
                && e.vehicle == null
                && e.rider == null
                && e.x == e.prevTickX
                && e.y == e.prevTickY
                && e.z == e.prevTickZ
                && e.yaw == e.prevYaw
                && e.pitch == e.prevPitch) {
            final net.minecraft.entity.living.ArmorStandEntity as =
                    (net.minecraft.entity.living.ArmorStandEntity) e;
            if (as.hurtTime == 0 && as.deathTime == 0) {
                final int slot = (e.getNetworkId() * 0x9E3779B1) >>> 22 & 1023;
                final net.minecraft.entity.Entity cam =
                        net.minecraft.client.Minecraft.getInstance().getCamera();
                final boolean far = cam != null && cam.getSquaredDistanceTo(e) > 1024.0;
                if ((++apex$count[slot] & (far ? 7 : 3)) != 0) {
                    ci.cancel();
                    return;
                }
            }
        }
        if (force
                && e instanceof net.minecraft.entity.living.LivingEntity
                && !(e instanceof net.minecraft.client.entity.living.player.LocalClientPlayerEntity)
                && e.vehicle == null
                && e.rider == null
                && e.time >= 40
                && !dev.apex.misc.FirstSight.drawnRecently(e)) {
            final net.minecraft.entity.living.LivingEntity le =
                    (net.minecraft.entity.living.LivingEntity) e;
            final net.minecraft.entity.Entity cam =
                    net.minecraft.client.Minecraft.getInstance().getCamera();
            if (le.hurtTime == 0
                    && le.deathTime == 0
                    && cam != null
                    && !e.isInWater()
                    && !e.isInLava()) {
                final double d2 = cam.getSquaredDistanceTo(e);
                final double min =
                        e instanceof net.minecraft.entity.living.player.PlayerEntity ? 576.0 : 64.0;
                if (d2 > min) {
                    final int slot = (e.getNetworkId() * 0x9E3779B1) >>> 22 & 1023;
                    if ((++apex$unseen[slot] & (d2 > 2304.0 ? 3 : 1)) != 0) {
                        ci.cancel();
                        return;
                    }
                }
            }
        }
        if ((!force) || !NpcCheck.isNpc(e)) {
            return;
        }
        if (e.x != e.prevTickX
                || e.y != e.prevTickY
                || e.z != e.prevTickZ
                || e.yaw != e.prevYaw
                || e.pitch != e.prevPitch
                || e.vehicle != null
                || e.rider != null) {
            return;
        }
        if (NpcCheck.skipTick(e)) {
            ci.cancel();
        }
    }
}
