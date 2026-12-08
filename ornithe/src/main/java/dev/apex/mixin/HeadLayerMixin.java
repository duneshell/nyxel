package dev.apex.mixin;

import com.mojang.authlib.GameProfile;
import dev.apex.misc.FastLayers;
import java.util.UUID;
import net.minecraft.client.render.entity.layer.WornSkullLayer;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WornSkullLayer.class, priority = 2000)
public abstract class HeadLayerMixin {
    @Inject(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$head(
            LivingEntity e,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float l,
            CallbackInfo ci) {
        if (!FastLayers.headNeeded(e)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V",
            at = @At("HEAD"),
            require = 0)
    private void apex$attachHead(
            LivingEntity e,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float l,
            CallbackInfo ci) {
        if (dev.apex.misc.Tableau.capturing) {
            dev.apex.misc.Legion.attach = 1;
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V",
            at = @At("RETURN"),
            require = 0)
    private void apex$attachHeadEnd(
            LivingEntity e,
            float f,
            float g,
            float h,
            float i,
            float j,
            float k,
            float l,
            CallbackInfo ci) {
        dev.apex.misc.Legion.attach = 0;
    }

    @Unique private static final int apex$N = 4096;
    @Unique private static final Object[] apex$key = new Object[apex$N];
    @Unique private static final GameProfile[] apex$val = new GameProfile[apex$N];

    @Unique
    private static GameProfile apex$cached(Object key) {
        final int s = System.identityHashCode(key) & (apex$N - 1);
        return apex$key[s] == key ? apex$val[s] : null;
    }

    @Unique
    private static GameProfile apex$store(Object key, GameProfile p) {
        final int s = System.identityHashCode(key) & (apex$N - 1);
        apex$key[s] = key;
        apex$val[s] = p;
        return p;
    }

    @Redirect(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/nbt/NbtUtils;readProfile(Lnet/minecraft/nbt/NbtCompound;)Lcom/mojang/authlib/GameProfile;"))
    private GameProfile apex$profile(NbtCompound nbt) {
        if (nbt == null) {
            return NbtUtils.readProfile(nbt);
        }
        final GameProfile p = apex$cached(nbt);
        if (p != null) {
            return p;
        }
        return apex$store(nbt, NbtUtils.readProfile(nbt));
    }

    @Redirect(
            method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V",
            require = 0,
            at = @At(value = "NEW", target = "com/mojang/authlib/GameProfile"))
    private GameProfile apex$nameProfile(UUID id, String name) {
        if ((id != null) || name == null) {
            return new GameProfile(id, name);
        }
        final GameProfile p = apex$cached(name);
        if (p != null) {
            return p;
        }
        return apex$store(name, new GameProfile(id, name));
    }
}
