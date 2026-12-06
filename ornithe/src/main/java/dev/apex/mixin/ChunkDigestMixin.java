package dev.apex.mixin;

import dev.apex.Apex;
import dev.apex.ApexConfig;
import dev.apex.misc.ChunkDigest;
import dev.apex.misc.ChunkDonor;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldChunk.class)
public abstract class ChunkDigestMixin implements ChunkDonor {
    @Shadow
    @Final
    private World world;
    @Shadow
    @Final
    private WorldChunkSection[] sections;
    @Shadow
    @Final
    private byte[] biomes;
    @Shadow
    @Final
    private int[] precipitationHeight;
    @Shadow
    @Final
    private int[] heightMap;
    @Shadow
    private int lowestHeight;
    @Shadow
    private boolean terrainPopulated;
    @Shadow
    private boolean lightPopulated;

    @Override
    public Object[] apex$sections() {
        return this.sections;
    }

    @Override
    public byte[] apex$biomes() {
        return this.biomes;
    }

    @Override
    public int[] apex$heightMap() {
        return this.heightMap;
    }

    @Override
    public int[] apex$precipitation() {
        return this.precipitationHeight;
    }

    @Override
    public int apex$lowest() {
        return this.lowestHeight;
    }

    @Override
    public boolean apex$terrainPopulated() {
        return this.terrainPopulated;
    }

    @Override
    public boolean apex$lightPopulated() {
        return this.lightPopulated;
    }

    @Inject(method = "update([BIZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$adopt(byte[] bytes, int mask, boolean full, CallbackInfo ci) {
        if (!full) {
            return;
        }
        final Thread game = Apex.clientThread;
        if (game == null || Thread.currentThread() != game) {
            return;
        }
        final ChunkDigest.Result r = ChunkDigest.take(bytes, mask);
        if (r == null || r.world != this.world) {
            return;
        }
        final ChunkDonor d = (ChunkDonor) (Object) r.chunk;
        final Object[] ds = d.apex$sections();
        final byte[] db = d.apex$biomes();
        final int[] dh = d.apex$heightMap();
        final int[] dp = d.apex$precipitation();
        if (ds.length != this.sections.length || db.length != this.biomes.length || dh.length != this.heightMap.length || dp.length != this.precipitationHeight.length) {
            return;
        }
        System.arraycopy(ds, 0, this.sections, 0, ds.length);
        System.arraycopy(db, 0, this.biomes, 0, db.length);
        System.arraycopy(dh, 0, this.heightMap, 0, dh.length);
        System.arraycopy(dp, 0, this.precipitationHeight, 0, dp.length);
        this.lowestHeight = d.apex$lowest();
        this.terrainPopulated = d.apex$terrainPopulated();
        this.lightPopulated = d.apex$lightPopulated();
        ci.cancel();
    }
}
