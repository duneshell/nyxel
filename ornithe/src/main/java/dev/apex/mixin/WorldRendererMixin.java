package dev.apex.mixin;

import dev.apex.cull.CullEngine;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.render.Culler;
import net.minecraft.entity.Entity;
import net.minecraft.client.render.world.RenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import java.util.Set;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Shadow
    private Set<RenderChunk> pendingChunks;

    @Inject(method = "setWorld", at = @At("HEAD"), require = 0)
    private void apex$world(net.minecraft.client.world.ClientWorld w, CallbackInfo ci) {
        dev.apex.misc.ChunkDebounce.clear();
        dev.apex.misc.FrameHold.invalidate();
    }

    @Inject(method = "compileChunksUntil", at = @At("HEAD"), require = 0)
    private void apex$release(long l, CallbackInfo ci) {
        dev.apex.misc.ChunkDebounce.release(this.pendingChunks);
    }

    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void apex$camera(Entity view, Culler camera, float partialTicks, CallbackInfo ci) {
        CullEngine.I.updateCamera(view, partialTicks);
        if (!dev.apex.misc.Hitchless.layerPass()) {
            dev.apex.misc.PlayerLod.frameStart();
        }
        dev.apex.misc.LabelBatch.begin();
        dev.apex.misc.EndPortalBatch.begin();
    }

    @Inject(method = "renderEntities", at = @At("RETURN"))
    private void apex$labels(Entity view, Culler camera, float partialTicks, CallbackInfo ci) {
        dev.apex.misc.EndPortalBatch.end();
        dev.apex.misc.LabelBatch.end();
    }
}
