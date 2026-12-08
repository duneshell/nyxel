package dev.apex.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "pl.tomgirl.pylon.window.DisplaySdl", remap = false)
public abstract class PylonDisplayMixin {
    @Inject(method = "update()V", at = @At("HEAD"), remap = false, require = 0)
    private void apex$glStart(CallbackInfo ci) {
        dev.apex.gl.LazyDraw.flush();
        apex$inUpdate = true;
    }

    @Inject(method = "update()V", at = @At("RETURN"), remap = false, require = 0)
    private void apex$updateEnd(CallbackInfo ci) {
        apex$inUpdate = false;
        dev.apex.misc.Hitchless.afterUpdate(this);
    }

    private static boolean apex$inUpdate;
    private static long apex$lastLate, apex$lastPoll;

    @Inject(
            method = "swapBuffers()V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$glSwap(CallbackInfo ci) {
        if (dev.apex.misc.Hitchless.ownsWindow()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setVSyncEnabled(Z)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$glVsync(boolean enabled, CallbackInfo ci) {
        if (dev.apex.misc.Hitchless.vsync(enabled)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "processMessages()V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$glWindowEnter(CallbackInfo ci) {
        final long now = System.nanoTime();
        if (apex$inUpdate) {
            if (now - apex$lastLate < 50_000_000L && now - apex$lastPoll < 8_000_000L) {
                ci.cancel();
                return;
            }
        } else {
            apex$lastLate = now;
            if (now - apex$lastPoll < 700_000L) {
                ci.cancel();
                return;
            }
        }
        apex$lastPoll = now;
    }

    @Inject(
            method = "makeCurrent()V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void nyxel$makeCurrent(CallbackInfo ci) {
        if (dev.apex.misc.Hitchless.makeCurrent()) {
            ci.cancel();
        }
    }

    @Inject(method = "destroy()V", at = @At("HEAD"), remap = false, require = 0)
    private void apex$glStop(CallbackInfo ci) {
        dev.apex.misc.Hitchless.shutdown();
        dev.apex.SessionLock.endIfClean();
    }
}
