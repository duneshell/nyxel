package dev.apex.mixin;

import dev.apex.misc.AudioDevice;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.Map;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.SoundSystemConfig;

@Mixin(SoundEngine.class)
public abstract class SoundGateMixin {
    @Shadow @org.spongepowered.asm.mixin.Final private SoundManager manager;
    @Shadow @org.spongepowered.asm.mixin.Final private Map<String, SoundInstance> eventsByChannel;
    @Shadow private boolean started;

    @Shadow
    public abstract void reload();

    @Unique private final Int2IntOpenHashMap apex$dup = new Int2IntOpenHashMap();
    @Unique private boolean apex$watching;

    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void apex$tick(CallbackInfo ci) {
        this.apex$dup.clear();
        if (dev.apex.audio.Audio.active()) {
            return;
        }
        if (!this.apex$watching && this.started) {
            this.apex$watching = true;
            AudioDevice.start();
        }
        if (this.started && AudioDevice.take()) {
            this.reload();
        }
    }

    @Inject(
            method = "play(Lnet/minecraft/client/sound/instance/SoundInstance;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$gate(SoundInstance s, CallbackInfo ci) {
        final boolean mine = dev.apex.audio.Audio.active() && dev.apex.audio.Audio.running();
        if ((!mine && !this.started) || s == null) {
            return;
        }
        final SoundPool pool = this.manager.get(s.getLocation());
        if (pool == null) {
            return;
        }
        final SoundCategory cat = pool.getCategory();
        if (cat == SoundCategory.MASTER
                || cat == SoundCategory.MUSIC
                || cat == SoundCategory.RECORDS) {
            return;
        }
        final int max = Math.max(8, SoundSystemConfig.getNumberNormalChannels());
        final int fill =
                mine ? dev.apex.audio.Audio.fill() : this.eventsByChannel.size() * 100 / max;
        final int limit =
                cat == SoundCategory.PLAYERS
                        ? 95
                        : cat == SoundCategory.MOBS
                                ? 90
                                : cat == SoundCategory.BLOCKS
                                        ? 80
                                        : cat == SoundCategory.ANIMALS ? 60 : 50;
        if (fill >= limit) {
            ci.cancel();
            return;
        }
        if (!s.isLooping()) {
            int h = s.getLocation().hashCode();
            h = h * 31 + MathHelper.floor(s.getX());
            h = h * 31 + MathHelper.floor(s.getY());
            h = h * 31 + MathHelper.floor(s.getZ());
            final int n = this.apex$dup.addTo(h, 1) + 1;
            if (n > 5) {
                ci.cancel();
            }
        }
    }
}
