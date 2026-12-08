package dev.apex.mixin;

import dev.apex.audio.Audio;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SoundEngine.class, priority = 1500)
public abstract class SoundCoreMixin {
    @Shadow @org.spongepowered.asm.mixin.Final private SoundManager manager;
    @Shadow @org.spongepowered.asm.mixin.Final private GameOptions options;

    @Shadow
    public abstract void reload();

    @Inject(method = "reload()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$reload(CallbackInfo ci) {
        if (Audio.active()) {
            Audio.reload(this.manager, this.options);
            ci.cancel();
        }
    }

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$tick(CallbackInfo ci) {
        if (Audio.fallBack()) {
            Audio.close();
            return;
        }
        if (Audio.active() && Audio.running()) {
            Audio.tick();
            ci.cancel();
        }
    }

    @Inject(method = "close()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$close(CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.close();
            ci.cancel();
        }
    }

    @Inject(method = "stop()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$stop(CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.stop();
            ci.cancel();
        }
    }

    @Inject(
            method = "stop(Lnet/minecraft/client/sound/instance/SoundInstance;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$stopOne(SoundInstance s, CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.stop(s);
            ci.cancel();
        }
    }

    @Inject(
            method = "play(Lnet/minecraft/client/sound/instance/SoundInstance;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$play(SoundInstance s, CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.play(s);
            ci.cancel();
        }
    }

    @Inject(
            method = "play(Lnet/minecraft/client/sound/instance/SoundInstance;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$playLater(SoundInstance s, int delay, CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.play(s, delay);
            ci.cancel();
        }
    }

    @Inject(
            method = "isPlaying(Lnet/minecraft/client/sound/instance/SoundInstance;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$isPlaying(SoundInstance s, CallbackInfoReturnable<Boolean> cir) {
        if (Audio.active() && Audio.running()) {
            cir.setReturnValue(Audio.isPlaying(s));
        }
    }

    @Inject(method = "pause()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$pause(CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.pause();
            ci.cancel();
        }
    }

    @Inject(method = "resume()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$resume(CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.resume();
            ci.cancel();
        }
    }

    @Inject(
            method = "setVolume(Lnet/minecraft/client/sound/SoundCategory;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$volume(SoundCategory c, float f, CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.setVolume(c, f);
            ci.cancel();
        }
    }

    @Inject(
            method = "updateListener(Lnet/minecraft/entity/living/player/PlayerEntity;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$listener(PlayerEntity p, float f, CallbackInfo ci) {
        if (Audio.active() && Audio.running()) {
            Audio.updateListener(p, f);
            ci.cancel();
        }
    }
}
