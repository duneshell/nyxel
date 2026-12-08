package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Lighting;
import dev.apex.misc.Hitchless;
import net.minecraft.client.entity.particle.ParticleManager;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class HitchlessLayerMixin {
    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/world/WorldRenderer;renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V"))
    private void nyxel$entities(
            WorldRenderer wr, Entity camera, Culler culler, float partial, Operation<Void> op) {
        dev.apex.misc.HitchShadow.MODEL_LOCK.lock();
        try {
            entities(wr, camera, culler, partial, op);
        } finally {
            dev.apex.misc.HitchShadow.MODEL_LOCK.unlock();
        }
    }

    private void entities(
            WorldRenderer wr, Entity camera, Culler culler, float partial, Operation<Void> op) {
        final int n = Hitchless.planLayers(partial);
        for (int j = 0; j < n; j++) {
            if (Hitchless.beginLayer(j, true)) {
                try {
                    op.call(wr, camera, culler, Hitchless.layerPartial(j));
                } finally {
                    Hitchless.endLayer();
                }
                Lighting.turnOn();
                ((GameRendererLightInvoker) this).nyxel$enableLightMap();
            }
        }
        op.call(wr, camera, culler, partial);
    }

    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/GameRenderer;renderItemInHand(FI)V"))
    private void nyxel$hand(GameRenderer self, float partial, int pass, Operation<Void> op) {
        nyxel$hand0(self, partial, pass, op);
    }

    private void nyxel$hand0(GameRenderer self, float partial, int pass, Operation<Void> op) {
        final int n = Hitchless.layerCount();
        for (int j = 0; j < n; j++) {
            if (Hitchless.beginHandLayer(j)) {
                try {
                    op.call(self, Hitchless.layerPartial(j), pass);
                } finally {
                    Hitchless.endHandLayer(j);
                }
            }
        }
        op.call(self, partial, pass);
    }

    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/GameRenderer;renderSnowAndRain(F)V"))
    private void nyxel$rain(GameRenderer self, float partial, Operation<Void> op) {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.world != null && mc.world.getRain(partial) > 0.0F) {
            final int n = Hitchless.layerCount();
            for (int j = 0; j < n; j++) {
                if (Hitchless.beginLayer(j, false)) {
                    try {
                        op.call(self, Hitchless.layerPartial(j));
                    } finally {
                        Hitchless.endLayer();
                    }
                }
            }
            if (Hitchless.beginRain()) {
                try {
                    op.call(self, partial);
                } finally {
                    Hitchless.endRain();
                }
            }
        }
        op.call(self, partial);
    }

    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/entity/particle/ParticleManager;renderLitParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void nyxel$litParticles(
            ParticleManager pm, Entity camera, float partial, Operation<Void> op) {
        final int n = Hitchless.layerCount();
        for (int j = 0; j < n; j++) {
            if (Hitchless.beginLayer(j, false)) {
                try {
                    op.call(pm, camera, Hitchless.layerPartial(j));
                } finally {
                    Hitchless.endLayer();
                }
                ((GameRendererLightInvoker) this).nyxel$enableLightMap();
            }
        }
        op.call(pm, camera, partial);
    }

    @WrapOperation(
            method = "render(IFJ)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/entity/particle/ParticleManager;renderParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void nyxel$particles(
            ParticleManager pm, Entity camera, float partial, Operation<Void> op) {
        nyxel$particles0(pm, camera, partial, op);
    }

    private void nyxel$particles0(
            ParticleManager pm, Entity camera, float partial, Operation<Void> op) {
        final int n = Hitchless.layerCount();
        for (int j = 0; j < n; j++) {
            if (Hitchless.beginLayer(j, false)) {
                try {
                    op.call(pm, camera, Hitchless.layerPartial(j));
                } finally {
                    Hitchless.endLayer();
                }
                Lighting.turnOff();
                ((GameRendererLightInvoker) this).nyxel$enableLightMap();
            }
        }
        op.call(pm, camera, partial);
    }
}
