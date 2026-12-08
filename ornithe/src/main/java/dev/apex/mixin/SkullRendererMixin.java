package dev.apex.mixin;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.apex.Apex;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.render.block.entity.SkullRenderer;
import net.minecraft.client.resource.skin.SkinManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkullRenderer.class)
public abstract class SkullRendererMixin {
    private static final int TTL = 200;
    private static final int MAX = 3072;

    private static final IdentityHashMap<GameProfile, dev.apex.misc.SkullCache.Texs> TEXTURES =
            new IdentityHashMap<>();
    private static final IdentityHashMap<MinecraftProfileTexture, dev.apex.misc.SkullCache.Ident>
            IDS = new IdentityHashMap<>();

    @Redirect(
            method =
                    "render(FFFLnet/minecraft/util/math/Direction;FILcom/mojang/authlib/GameProfile;I)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/resource/skin/SkinManager;getTextures(Lcom/mojang/authlib/GameProfile;)Ljava/util/Map;"))
    private Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> apex$textures(
            SkinManager manager, GameProfile profile) {
        final int now = Apex.tick;
        dev.apex.misc.SkullCache.Texs t = TEXTURES.get(profile);
        if (t != null && now >= t.tick && now - t.tick < TTL) {
            return t.map;
        }
        Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> map =
                manager.getTextures(profile);
        if (TEXTURES.size() >= MAX) {
            TEXTURES.clear();
        }
        TEXTURES.put(profile, new dev.apex.misc.SkullCache.Texs(map, now));
        return map;
    }

    @Redirect(
            method =
                    "render(FFFLnet/minecraft/util/math/Direction;FILcom/mojang/authlib/GameProfile;I)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/resource/skin/SkinManager;register(Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;Lcom/mojang/authlib/minecraft/MinecraftProfileTexture$Type;)Lnet/minecraft/resource/Identifier;"))
    private Identifier apex$register(
            SkinManager manager,
            MinecraftProfileTexture texture,
            MinecraftProfileTexture.Type type) {
        final int now = Apex.tick;
        dev.apex.misc.SkullCache.Ident i = IDS.get(texture);
        if (i != null && now >= i.tick && now - i.tick < TTL) {
            return i.id;
        }
        Identifier id = manager.register(texture, type);
        if (IDS.size() >= MAX) {
            IDS.clear();
        }
        IDS.put(texture, new dev.apex.misc.SkullCache.Ident(id, now));
        return id;
    }

    @Shadow
    public abstract void render(
            float f,
            float g,
            float h,
            net.minecraft.util.math.Direction direction,
            float i,
            int j,
            GameProfile profile,
            int k);

    private static boolean apex$recording;

    @Inject(
            method =
                    "render(FFFLnet/minecraft/util/math/Direction;FILcom/mojang/authlib/GameProfile;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$headList(
            float x,
            float y,
            float z,
            net.minecraft.util.math.Direction facing,
            float rot,
            int type,
            GameProfile profile,
            int stage,
            CallbackInfo ci) {
        if ((apex$recording || stage >= 0)
                || dev.apex.misc.StillCache.isOpen()
                || dev.apex.misc.Tableau.capturing) {
            return;
        }
        long key = 0x5C0ADL;
        key = key * 31 + (facing == null ? -1 : facing.ordinal());
        key = key * 31 + Float.floatToIntBits(rot);
        key = key * 31 + type;
        key = key * 31 + (profile == null ? 0 : profile.hashCode());
        com.mojang.blaze3d.platform.GlStateManager.pushMatrix();
        com.mojang.blaze3d.platform.GlStateManager.translatef(x, y, z);
        try {
            if (dev.apex.misc.StillCache.shape(key, true)) {
                ci.cancel();
                return;
            }
            if (dev.apex.misc.StillCache.isOpen()) {
                apex$recording = true;
                try {
                    this.render(0.0F, 0.0F, 0.0F, facing, rot, type, profile, stage);
                } finally {
                    apex$recording = false;
                    dev.apex.misc.StillCache.end();
                }
                ci.cancel();
            }
        } finally {
            com.mojang.blaze3d.platform.GlStateManager.popMatrix();
        }
    }

    @Inject(
            method =
                    "render(FFFLnet/minecraft/util/math/Direction;FILcom/mojang/authlib/GameProfile;I)V",
            at = @At("RETURN"),
            require = 0)
    private void nyxel$headJudge(
            float x,
            float y,
            float z,
            net.minecraft.util.math.Direction facing,
            float rot,
            int type,
            GameProfile profile,
            int stage,
            CallbackInfo ci) {
        dev.apex.misc.StillCache.judge();
    }
}
