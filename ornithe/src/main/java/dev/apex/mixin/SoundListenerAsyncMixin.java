package dev.apex.mixin;

import dev.apex.misc.SoundAsync;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "paulscode.sound.SoundSystem", remap = false)
public abstract class SoundListenerAsyncMixin {
    @Shadow
    public abstract void setListenerPosition(float x, float y, float z);

    @Shadow
    public abstract void setListenerOrientation(
            float lx, float ly, float lz, float ux, float uy, float uz);

    @Shadow
    public abstract void newSource(
            boolean priority,
            String name,
            java.net.URL url,
            String id,
            boolean loop,
            float x,
            float y,
            float z,
            int att,
            float rolloff);

    @Shadow
    public abstract void newStreamingSource(
            boolean priority,
            String name,
            java.net.URL url,
            String id,
            boolean loop,
            float x,
            float y,
            float z,
            int att,
            float rolloff);

    @Shadow
    public abstract void setPitch(String name, float v);

    @Shadow
    public abstract void setVolume(String name, float v);

    @Shadow
    public abstract void setPosition(String name, float x, float y, float z);

    @Shadow
    public abstract void play(String name);

    @Shadow
    public abstract void pause(String name);

    @Shadow
    public abstract void stop(String name);

    @Shadow
    public abstract void removeSource(String name);

    @Inject(
            method = "newSource(ZLjava/lang/String;Ljava/net/URL;Ljava/lang/String;ZFFFIF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$newSource(
            boolean p,
            String n,
            java.net.URL u,
            String i,
            boolean l,
            float x,
            float y,
            float z,
            int a,
            float r,
            CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.newSource(p, n, u, i, l, x, y, z, a, r));
            ci.cancel();
        }
    }

    @Inject(
            method =
                    "newStreamingSource(ZLjava/lang/String;Ljava/net/URL;Ljava/lang/String;ZFFFIF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$newStream(
            boolean p,
            String n,
            java.net.URL u,
            String i,
            boolean l,
            float x,
            float y,
            float z,
            int a,
            float r,
            CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.newStreamingSource(p, n, u, i, l, x, y, z, a, r));
            ci.cancel();
        }
    }

    @Inject(
            method = "setPitch(Ljava/lang/String;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$pitch(String n, float v, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.setPitch(n, v));
            ci.cancel();
        }
    }

    @Inject(
            method = "setVolume(Ljava/lang/String;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$volume(String n, float v, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.setVolume(n, v));
            ci.cancel();
        }
    }

    @Inject(
            method = "setPosition(Ljava/lang/String;FFF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$position(String n, float x, float y, float z, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.setPosition(n, x, y, z));
            ci.cancel();
        }
    }

    @Inject(
            method = "play(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$play(String n, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.play(n));
            ci.cancel();
        }
    }

    @Inject(
            method = "pause(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$pause(String n, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.pause(n));
            ci.cancel();
        }
    }

    @Inject(
            method = "stop(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$stop(String n, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.stop(n));
            ci.cancel();
        }
    }

    @Inject(
            method = "removeSource(Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$remove(String n, CallbackInfo ci) {
        if (!SoundAsync.isWorker()) {
            SoundAsync.command(() -> this.removeSource(n));
            ci.cancel();
        }
    }

    @Inject(
            method = "setListenerPosition(FFF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$pos(float x, float y, float z, CallbackInfo ci) {
        if (SoundAsync.isWorker()) {
            return;
        }
        SoundAsync.position(() -> this.setListenerPosition(x, y, z));
        ci.cancel();
    }

    @Inject(
            method = "setListenerOrientation(FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void apex$ori(
            float lx, float ly, float lz, float ux, float uy, float uz, CallbackInfo ci) {
        if (SoundAsync.isWorker()) {
            return;
        }
        SoundAsync.orientation(() -> this.setListenerOrientation(lx, ly, lz, ux, uy, uz));
        ci.cancel();
    }
}
