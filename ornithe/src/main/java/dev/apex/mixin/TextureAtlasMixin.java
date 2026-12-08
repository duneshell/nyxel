package dev.apex.mixin;

import dev.apex.ApexConfig;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.Resource;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
public abstract class TextureAtlasMixin {
    @Shadow private Map<String, TextureAtlasSprite> spritesToLoad;

    @Shadow
    private Identifier getResourceId(Identifier id, int level) {
        return id;
    }

    @Inject(method = "loadAndStitch", at = @At("HEAD"), require = 0)
    private void apex$prefetch(ResourceManager rm, CallbackInfo ci) {
        final List<Identifier> ids = new ArrayList<>(this.spritesToLoad.size());
        for (TextureAtlasSprite sp : this.spritesToLoad.values()) {
            ids.add(this.getResourceId(new Identifier(sp.getName()), 0));
        }
        dev.apex.misc.ReloadBoost.prefetch(ids, rm);
    }

    @Redirect(
            method = "loadAndStitch",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/resource/Resource;asStream()Ljava/io/InputStream;"))
    private java.io.InputStream apex$stream(Resource r) {
        dev.apex.misc.TexturePredecode.at(r.getLocation().toString());
        return r.asStream();
    }

    @Inject(method = "loadAndStitch", at = @At("RETURN"), require = 0)
    private void apex$loaded(ResourceManager rm, CallbackInfo ci) {
        dev.apex.misc.TexturePredecode.clearCurrent();
    }

    @Redirect(
            method = "loadAndStitch",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 0,
                            target =
                                    "Lnet/minecraft/client/render/texture/TextureAtlasSprite;applyMipmaps(I)V"))
    private void apex$mip(TextureAtlasSprite sprite, int level) {
        dev.apex.misc.ReloadBoost.mip(sprite, level);
    }

    @Redirect(
            method = "loadAndStitch",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 1,
                            target =
                                    "Lnet/minecraft/client/render/texture/TextureAtlasSprite;applyMipmaps(I)V"))
    private void apex$mipMissing(TextureAtlasSprite sprite, int level) {
        dev.apex.misc.ReloadBoost.awaitMips();
        sprite.applyMipmaps(level);
    }

    @Unique private long apex$start;

    @Unique
    private final IdentityHashMap<TextureAtlasSprite, int[]> apex$late = new IdentityHashMap<>();

    @Inject(method = "bindAndTick()V", at = @At("HEAD"), require = 0)
    private void apex$begin(CallbackInfo ci) {
        this.apex$start = System.nanoTime();
    }

    @Inject(method = "bindAndTick()V", at = @At("RETURN"), require = 0)
    private void apex$end(CallbackInfo ci) {
        if (this.apex$start != 0L) {
            dev.apex.misc.Cadence.spent(System.nanoTime() - this.apex$start);
        }
    }

    @Redirect(
            method = "bindAndTick()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/texture/TextureAtlasSprite;tick()V"))
    private void apex$tick(TextureAtlasSprite sprite) {
        long budget = dev.apex.misc.Cadence.scaled(ApexConfig.animBudgetMicros * 1000L);
        if (budget > 0L) {
            budget = dev.apex.misc.Cadence.allowance(Math.min(budget, 50_000L), budget);
        }
        if (budget > 0L && System.nanoTime() - this.apex$start > budget) {
            int[] late = this.apex$late.get(sprite);
            if (late == null) {
                late = new int[1];
                this.apex$late.put(sprite, late);
            }
            if (late[0] < 3) {
                late[0]++;
                return;
            }
        }
        int[] late = this.apex$late.get(sprite);
        if (late != null) {
            late[0] = 0;
        }
        sprite.tick();
    }
}
