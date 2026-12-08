package dev.apex.mixin;

import dev.apex.cull.CullEngine;
import dev.apex.misc.Pacer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"), require = 0)
    private void apex$tickBegin(CallbackInfo ci) {
        dev.apex.misc.NetLerp.onTick();
        dev.apex.misc.HitchLog.tickBegin();
    }

    @Inject(method = "printCrashReport", at = @At("HEAD"))
    private void apex$crashed(net.minecraft.util.crash.CrashReport report, CallbackInfo ci) {
        dev.apex.SessionLock.crashed();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void apex$tick(CallbackInfo ci) {
        dev.apex.misc.HitchLog.tickEnd();
        dev.apex.Apex.tick++;
        dev.apex.Apex.clientThread = Thread.currentThread();
        CullEngine.I.onTick((Minecraft) (Object) this);
    }

    @Redirect(
            method = "runGame",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;sync(I)V"),
            require = 0)
    private void apex$sync(int fps) {
        if (fps == 30) {
            fps = 120;
        }
        Pacer.sync(fps);
        Pacer.lateInput();
    }

    @Inject(method = "reloadResources", at = @At("RETURN"), require = 0)
    private void apex$reloaded(CallbackInfo ci) {
        dev.apex.misc.Reload.done();
        dev.apex.misc.FrameHold.invalidate();
    }

    @Inject(
            method = "logGlError(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void nyxel$sparseGlErrors(String where, CallbackInfo ci) {
        if (dev.apex.misc.FrameLean.skipErrorPoll()) {
            ci.cancel();
            return;
        }
        dev.apex.misc.FrameLean.poll(where);
        ci.cancel();
    }

    @Redirect(
            method = "runGame",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V", remap = false),
            require = 0)
    private void nyxel$noYield() {}

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "runGame",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V"))
    private void nyxel$screenBind(
            com.mojang.blaze3d.pipeline.RenderTarget rt,
            boolean viewport,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> op) {
        if (!dev.apex.mc.FramePasses.deferScreen(viewport)) {
            op.call(rt, viewport);
        }
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "runGame",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/render/GameRenderer;render(FJ)V"))
    private void nyxel$skipRender(
            net.minecraft.client.render.GameRenderer gr,
            float f,
            long l,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> op) {
        if (dev.apex.misc.Hitchless.skipFrame() || dev.apex.misc.Hitchless.staticDrop(f)) {
            dev.apex.mc.FramePasses.dropScreen();
            dev.apex.mc.Renderer.preFrame();
            return;
        }
        dev.apex.mc.FramePasses.drawn();
        op.call(gr, f, l);
    }

    @org.spongepowered.asm.mixin.Unique private static long nyxel$qLog;

    @Inject(method = "updateDisplay", at = @At("HEAD"), require = 0)
    private void nyxel$beforeSwap(CallbackInfo ci) {
        dev.apex.ui.Bench.beforeSwap();
        dev.apex.gl.FrameFence.frameEnd();
        dev.apex.misc.SiteMemo.frameEnd();
        dev.apex.misc.Hitchless.flushAndPublish();
    }

    @Inject(method = "updateDisplay", at = @At("RETURN"), require = 0)
    private void apex$afterPresent(CallbackInfo ci) {
        dev.apex.misc.Hitchless.frameSkipped = false;
        dev.apex.ui.Bench.frame();
        dev.apex.terrain.TerrainStats.frame();
        dev.apex.misc.HitchLog.frame();
        dev.apex.misc.JoinProbe.frame();
        dev.apex.misc.QueryMirror.tick();
        if (dev.apex.gl.FrameFence.on()) {
            dev.apex.gl.FrameFence.limitQueue(100_000_000L, 128, 50_000_000L);
        }
        final long qNow = System.nanoTime();
        if (qNow - nyxel$qLog > 10_000_000_000L) {
            nyxel$qLog = qNow;
        }
        dev.apex.misc.Background.pace();
        dev.apex.misc.Legion.warmup();
        dev.apex.misc.Cadence.frame();
        dev.apex.misc.LightEngine.frameSlice();
        dev.apex.model.ModelBatch.frameReset();
        dev.apex.misc.FrameHold.frameEnd();
        dev.apex.gl.Del.frame();
    }

    @Redirect(
            method = "runGame",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GlStateManager;clear(I)V"),
            require = 0)
    private void apex$clear(int mask) {
        if (com.mojang.blaze3d.platform.GLX.useFbo()) {
            return;
        }
        com.mojang.blaze3d.platform.GlStateManager.clear(mask);
    }

    @org.spongepowered.asm.mixin.Shadow public net.minecraft.world.HitResult crosshairTarget;

    private static final boolean apex$oldAnimations =
            net.fabricmc.loader.api.FabricLoader.getInstance()
                    .isModLoaded("axolotlclient-oldanimations");

    @Inject(method = "doAttack()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$noTarget(CallbackInfo ci) {
        if (apex$oldAnimations && this.crosshairTarget == null) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "runGame",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;draw(II)V"),
            require = 0)
    private void apex$present(com.mojang.blaze3d.pipeline.RenderTarget rt, int w, int h) {
        if (dev.apex.misc.Hitchless.frameSkipped) {
            return;
        }
        if (dev.apex.misc.Hitchless.present(rt, w, h)) {
            return;
        }
        if ((!com.mojang.blaze3d.platform.GLX.useFbo())
                || rt.viewWidth != w
                || rt.viewHeight != h
                || rt.frameBufferId <= 0) {
            rt.draw(w, h);
            return;
        }
        org.lwjgl.opengl.GL30.glBindFramebuffer(36008, rt.frameBufferId);
        org.lwjgl.opengl.GL30.glBindFramebuffer(36009, 0);
        dev.apex.gl.Brk.blit(0, 0, w, h, 0, 0, w, h, 16384, 9728);
        org.lwjgl.opengl.GL30.glBindFramebuffer(36160, 0);
        com.mojang.blaze3d.platform.GlStateManager.viewport(0, 0, w, h);
    }

    @Redirect(
            method = "runGame",
            at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z", ordinal = 0),
            require = 0)
    private boolean apex$drainEmpty(java.util.Queue<?> queue) {
        return !dev.apex.misc.TaskBudget.pending(
                queue, ((net.minecraft.client.Minecraft) (Object) this).world != null);
    }
}
