package dev.apex.mixin;

import net.minecraft.scoreboard.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Scoreboard.class)
public abstract class ScoreboardVersionMixin {
    @Inject(
            method = {
                "createObjective",
                "removeObjective",
                "setDisplayObjective",
                "removeScore",
                "getScore",
                "addTeam",
                "removeTeam",
                "addMemberToTeam",
                "removeMemberFromTeam",
                "onObjectiveCreated",
                "onObjectiveUpdated",
                "onObjectiveRemoved",
                "onScoreUpdated",
                "onScoresRemoved",
                "onScoreRemoved",
                "onTeamAdded",
                "onTeamUpdated",
                "onTeamRemoved",
                "onEntityRemoved"
            },
            at = @At("HEAD"),
            require = 0)
    private void apex$changed(CallbackInfo ci) {
        dev.apex.Apex.hudVersion++;
    }
}
