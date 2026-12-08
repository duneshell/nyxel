package dev.apex.mixin;

import dev.apex.Apex;
import net.minecraft.client.world.chunk.ClientChunkCache;
import net.minecraft.util.Long2ObjectHashMap;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {
    @Unique private final long[] apex$keys = new long[256];
    @Unique private final WorldChunk[] apex$chunks = new WorldChunk[256];

    @Unique
    private static int apex$slot(int x, int z) {
        return ((x * 0x9E3779B1 ^ z * 0x85EBCA6B) >>> 12) & 255;
    }

    @Unique
    private static long apex$key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    @Redirect(
            method = "getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/util/Long2ObjectHashMap;get(J)Ljava/lang/Object;"))
    private Object apex$cached(Long2ObjectHashMap<?> map, long key, int x, int z) {
        if (Thread.currentThread() != Apex.clientThread) {
            return map.get(key);
        }
        final int s = apex$slot(x, z);
        final long k = apex$key(x, z);
        final WorldChunk c = this.apex$chunks[s];
        if (c != null && this.apex$keys[s] == k) {
            return c;
        }
        final Object o = map.get(key);
        if (o instanceof WorldChunk) {
            final WorldChunk w = (WorldChunk) o;
            if (w.chunkX == x && w.chunkZ == z) {
                this.apex$keys[s] = k;
                this.apex$chunks[s] = w;
            }
        }
        return o;
    }

    @Inject(method = "unloadChunk(II)V", at = @At("HEAD"), require = 0)
    private void apex$clearOnUnload(int x, int z, CallbackInfo ci) {
        dev.apex.cull.ChunkIndex.LOADED.remove(x, z);
        java.util.Arrays.fill(this.apex$chunks, null);
    }

    @Inject(
            method = "generateChunk(II)Lnet/minecraft/world/chunk/WorldChunk;",
            at = @At("HEAD"),
            require = 0)
    private void apex$clearOnLoad(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        java.util.Arrays.fill(this.apex$chunks, null);
    }

    @Inject(method = "generateChunk(II)Lnet/minecraft/world/chunk/WorldChunk;", at = @At("RETURN"))
    private void apex$index(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        dev.apex.cull.ChunkIndex.LOADED.put(x, z, cir.getReturnValue());
    }
}
