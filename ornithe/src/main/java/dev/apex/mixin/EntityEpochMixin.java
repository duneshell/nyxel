package dev.apex.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.apex.mc.Entities;

@Mixin(WorldChunk.class)
public abstract class EntityEpochMixin {
    @Inject(method = "addEntity(Lnet/minecraft/entity/Entity;)V", at = @At("HEAD"), require = 0)
    private void apex$add(Entity e, CallbackInfo ci) {
        Entities.epoch++;
    }

    @Inject(method = "removeEntity(Lnet/minecraft/entity/Entity;)V", at = @At("HEAD"), require = 0)
    private void apex$remove(Entity e, CallbackInfo ci) {
        Entities.epoch++;
    }

    @Inject(method = "removeEntity(Lnet/minecraft/entity/Entity;I)V", at = @At("HEAD"), require = 0)
    private void apex$remove2(Entity e, int i, CallbackInfo ci) {
        Entities.epoch++;
    }

    @Inject(method = "load()V", at = @At("HEAD"), require = 0)
    private void apex$load(CallbackInfo ci) {
        Entities.epoch++;
    }

    @Inject(method = "unload()V", at = @At("HEAD"), require = 0)
    private void apex$unload(CallbackInfo ci) {
        Entities.epoch++;
    }
}
