package dev.apex.mixin;

import dev.apex.misc.EntityEngine;
import net.minecraft.client.render.model.entity.ArmorStandModel;
import net.minecraft.client.render.model.entity.BatModel;
import net.minecraft.client.render.model.entity.BlazeModel;
import net.minecraft.client.render.model.entity.BoatModel;
import net.minecraft.client.render.model.entity.ChickenModel;
import net.minecraft.client.render.model.entity.CreeperModel;
import net.minecraft.client.render.model.entity.EndermiteModel;
import net.minecraft.client.render.model.entity.GhastModel;
import net.minecraft.client.render.model.entity.GuardianModel;
import net.minecraft.client.render.model.entity.HorseModel;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.IronGolemModel;
import net.minecraft.client.render.model.entity.LeashModel;
import net.minecraft.client.render.model.entity.MagmaCubeModel;
import net.minecraft.client.render.model.entity.MinecartModel;
import net.minecraft.client.render.model.entity.OcelotModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.model.entity.QuadrupedModel;
import net.minecraft.client.render.model.entity.RabbitModel;
import net.minecraft.client.render.model.entity.SilverfishModel;
import net.minecraft.client.render.model.entity.SlimeModel;
import net.minecraft.client.render.model.entity.SnowGolemModel;
import net.minecraft.client.render.model.entity.SpiderModel;
import net.minecraft.client.render.model.entity.SquidModel;
import net.minecraft.client.render.model.entity.VillagerModel;
import net.minecraft.client.render.model.entity.WitherModel;
import net.minecraft.client.render.model.entity.WolfModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
        value = {
            QuadrupedModel.class,
            ChickenModel.class,
            HumanoidModel.class,
            PlayerModel.class,
            BatModel.class,
            BlazeModel.class,
            CreeperModel.class,
            EndermiteModel.class,
            GuardianModel.class,
            IronGolemModel.class,
            MagmaCubeModel.class,
            SilverfishModel.class,
            SlimeModel.class,
            SnowGolemModel.class,
            SpiderModel.class,
            SquidModel.class,
            VillagerModel.class,
            WitherModel.class,
            GhastModel.class,
            BoatModel.class,
            MinecartModel.class,
            OcelotModel.class,
            RabbitModel.class,
            WolfModel.class,
            ArmorStandModel.class,
            LeashModel.class,
            HorseModel.class,
            net.minecraft.client.render.model.block.entity.SkullModel.class,
            net.minecraft.client.render.model.block.entity.HumanoidSkullModel.class
        },
        priority = 500)
public abstract class EntityEngineMixin {
    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$engine(
            Entity e, float f, float g, float h, float i, float j, float k, CallbackInfo ci) {
        if (EntityEngine.render(this, e, f, g, h, i, j, k)) {
            ci.cancel();
        }
    }
}
