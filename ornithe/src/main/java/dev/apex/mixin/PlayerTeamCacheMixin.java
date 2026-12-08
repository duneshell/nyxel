package dev.apex.mixin;

import dev.apex.misc.NameCache;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.scoreboard.team.AbstractTeam;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntity.class)
public abstract class PlayerTeamCacheMixin {
    @Unique private AbstractTeam apex$team;
    @Unique private int apex$teamStamp;

    @Inject(
            method = "getScoreboardTeam()Lnet/minecraft/scoreboard/team/AbstractTeam;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$teamGet(CallbackInfoReturnable<AbstractTeam> cir) {
        if (NameCache.inLabel) {
            final int now = ((net.minecraft.entity.Entity) (Object) this).time;
            if (apex$teamStamp != 0 && now - apex$teamStamp >= 0 && now - apex$teamStamp < 10) {
                cir.setReturnValue(apex$team);
            }
        }
    }

    @Inject(
            method = "getScoreboardTeam()Lnet/minecraft/scoreboard/team/AbstractTeam;",
            at = @At("RETURN"),
            require = 0)
    private void apex$teamPut(CallbackInfoReturnable<AbstractTeam> cir) {
        if (NameCache.inLabel) {
            apex$team = cir.getReturnValue();
            apex$teamStamp = Math.max(1, ((net.minecraft.entity.Entity) (Object) this).time);
        }
    }
}
