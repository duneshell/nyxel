package dev.apex.mixin;

import dev.apex.model.ModelBatch;
import net.minecraft.client.render.model.entity.ArmorStandModel;
import net.minecraft.client.render.model.entity.BatModel;
import net.minecraft.client.render.model.entity.BlazeModel;
import net.minecraft.client.render.model.entity.ChickenModel;
import net.minecraft.client.render.model.entity.CreeperModel;
import net.minecraft.client.render.model.entity.EndermiteModel;
import net.minecraft.client.render.model.entity.GhastModel;
import net.minecraft.client.render.model.entity.GuardianModel;
import net.minecraft.client.render.model.entity.HorseModel;
import net.minecraft.client.render.model.entity.IronGolemModel;
import net.minecraft.client.render.model.entity.MagmaCubeModel;
import net.minecraft.client.render.model.entity.OcelotModel;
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
            ArmorStandModel.class,
            BatModel.class,
            BlazeModel.class,
            ChickenModel.class,
            CreeperModel.class,
            EndermiteModel.class,
            GhastModel.class,
            GuardianModel.class,
            HorseModel.class,
            IronGolemModel.class,
            MagmaCubeModel.class,
            OcelotModel.class,
            QuadrupedModel.class,
            RabbitModel.class,
            SilverfishModel.class,
            SlimeModel.class,
            SnowGolemModel.class,
            SpiderModel.class,
            SquidModel.class,
            VillagerModel.class,
            WitherModel.class,
            WolfModel.class,
            net.minecraft.client.render.model.entity.EnderDragonModel.class
        },
        priority = 2000)
public abstract class MobBatchMixin {
    @Inject(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("HEAD"), require = 0)
    private void apex$begin(
            Entity e, float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        ModelBatch.begin();
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$end(
            Entity e, float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        ModelBatch.end();
    }
}
