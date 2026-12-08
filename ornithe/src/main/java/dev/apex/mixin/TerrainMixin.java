package dev.apex.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.Lighting;
import dev.apex.mc.Entities;
import dev.apex.mc.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.projectile.WitherSkullEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WorldRenderer.class, priority = 900)
public abstract class TerrainMixin {
    @Shadow private Minecraft minecraft;
    @Shadow private int viewDistance;

    @Shadow
    public abstract void reload();

    @Shadow private ClientWorld world;
    @Shadow @Final private EntityRenderDispatcher entityRenderDispatcher;
    @Shadow private int globalEntityCount;

    @Unique private final Entities apex$entities = new Entities();
    @Unique private boolean apex$inSetWorld;

    @Inject(method = "setWorld", at = @At("HEAD"))
    private void apex$beginSetWorld(@Coerce World w, CallbackInfo ci) {
        this.apex$inSetWorld = true;
        dev.apex.cull.ChunkIndex.LOADED.clear();
    }

    @Inject(method = "setWorld", at = @At("RETURN"))
    private void apex$endSetWorld(@Coerce World w, CallbackInfo ci) {
        this.apex$inSetWorld = false;
        Renderer.setWorld(w, this.minecraft.options.viewDistance);
    }

    @Inject(method = "reload()V", at = @At("RETURN"))
    private void apex$reload(CallbackInfo ci) {
        if (!this.apex$inSetWorld) {
            Renderer.reload(this.minecraft.options.viewDistance);
        }
    }

    @Inject(
            method =
                    "render(Lnet/minecraft/client/render/block/BlockLayer;DILnet/minecraft/entity/Entity;)I",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$render(
            BlockLayer layer,
            double ticks,
            int anaglyphRenderPass,
            Entity view,
            CallbackInfoReturnable<Integer> cir) {
        if (!Renderer.nyxelOwnsLayer()) {
            return;
        }
        Lighting.turnOff();
        final double x = view.prevTickX + (view.x - view.prevTickX) * ticks;
        final double y = view.prevTickY + (view.y - view.prevTickY) * ticks;
        final double z = view.prevTickZ + (view.z - view.prevTickZ) * ticks;
        this.minecraft.gameRenderer.enableLightMap();
        final boolean held = dev.apex.misc.FrameHold.layerBegin(layer, (float) ticks);
        if (!held) {
            Renderer.draw(layer, x, y, z);
        }
        this.minecraft.gameRenderer.disableLightMap();
        dev.apex.misc.FrameHold.layerEnd(layer);
        if (Renderer.nyxelOwnsLayer()) {
            cir.setReturnValue(1);
        }
    }

    @Inject(
            method =
                    "setupRender(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/render/Culler;IZ)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$setupRender(
            Entity camera,
            double tickDelta,
            Culler culler,
            int frame,
            boolean loadChunks,
            CallbackInfo ci) {
        if (Renderer.terrainFailed()) {
            return;
        }
        this.apex$inSetWorld = false;
        if (this.minecraft.options.viewDistance != this.viewDistance) {
            this.reload();
        }
        if (!Renderer.setupDone()) {
            Renderer.setup(camera, tickDelta);
        }
        ci.cancel();
    }

    @Inject(method = "markDirty(IIIIII)V", at = @At("HEAD"), cancellable = true)
    private void apex$markDirty(
            int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo ci) {
        Renderer.markDirty(minX, minY, minZ, maxX, maxY, maxZ);
        if (!Renderer.terrainFailed()) {
            ci.cancel();
        }
    }

    @Inject(method = "compileChunksUntil(J)V", at = @At("HEAD"), cancellable = true)
    private void apex$compileChunksUntil(long time, CallbackInfo ci) {
        if (!Renderer.terrainFailed()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderEntities",
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/render/world/WorldRenderer;globalBlockEntities:Ljava/util/Set;",
                            ordinal = 0))
    private void apex$blockEntities(
            CallbackInfo ci, @Local(ordinal = 0, argsOnly = true) float partialTicks) {
        Renderer.blockEntities(partialTicks);
    }

    @Inject(
            method = "renderEntities",
            at =
                    @At(
                            value = "INVOKE_STRING",
                            target =
                                    "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V",
                            args = "ldc=entities"))
    private void apex$entities(
            Entity camera,
            Culler culler,
            float tickDelta,
            CallbackInfo ci,
            @Local(ordinal = 0) double d,
            @Local(ordinal = 1) double e,
            @Local(ordinal = 2) double g) {
        final BlockPos.Mutable pos = new BlockPos.Mutable();
        final Entity cam = this.minecraft.getCamera();
        final boolean sleeping = cam instanceof LivingEntity && ((LivingEntity) cam).isSleeping();
        final double ox = cam.prevTickX + (cam.x - cam.prevTickX) * tickDelta;
        final double oy = cam.prevTickY + (cam.y - cam.prevTickY) * tickDelta;
        final double oz = cam.prevTickZ + (cam.z - cam.prevTickZ) * tickDelta;
        if (dev.apex.misc.Tableau.capturing) {
            dev.apex.misc.Tableau.abortCapture();
        }
        for (final Entity entity : this.apex$entities.of(this.world)) {
            final boolean nyxel$seen =
                    dev.apex.misc.Visibility.test(
                            this.entityRenderDispatcher, entity, culler, d, e, g);
            if (!nyxel$seen && entity.rider != this.minecraft.player) {
                if (entity instanceof WitherSkullEntity) {
                    this.minecraft.getEntityRenderDispatcher().renderNameTag(entity, tickDelta);
                } else if (dev.apex.misc.Visibility.tagOnly == entity) {
                    ((EntityRendererBind) (Object) this.entityRenderDispatcher.getRenderer(entity))
                            .apex$renderNameTag(
                                    entity,
                                    entity.prevTickX
                                            + (entity.x - entity.prevTickX) * tickDelta
                                            - ox,
                                    entity.prevTickY
                                            + (entity.y - entity.prevTickY) * tickDelta
                                            - oy,
                                    entity.prevTickZ
                                            + (entity.z - entity.prevTickZ) * tickDelta
                                            - oz);
                }
                continue;
            }
            if (entity == cam && this.minecraft.options.perspective == 0 && !sleeping) {
                continue;
            }
            if (entity.y >= 0.0 && entity.y < 256.0) {
                pos.set(
                        MathHelper.floor(entity.x),
                        MathHelper.floor(entity.y),
                        MathHelper.floor(entity.z));
                final boolean nyxel$loaded = this.world.isChunkLoaded(pos);
                if (!nyxel$loaded) {
                    continue;
                }
            }
            this.globalEntityCount++;
            final boolean nyxel$lane =
                    dev.apex.misc.Tableau.lane(
                            this.entityRenderDispatcher, entity, tickDelta, ox, oy, oz);
            if (nyxel$lane) {
                dev.apex.misc.Tableau.leak(entity);
                continue;
            }
            this.entityRenderDispatcher.renderSecondPass(entity, tickDelta);
            dev.apex.misc.Tableau.leak(entity);
            dev.apex.misc.Quiet.flag(4);
        }
    }

    @Inject(method = "getChunkDebugInfo()Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void apex$chunkDebugInfo(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(Renderer.debug());
    }
}
