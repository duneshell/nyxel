package dev.apex.mixin;

import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import net.minecraft.item.ArmorItem;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractArmorLayer.class)
public abstract class ArmorLayerMixin {
    private static final Identifier[] CACHE = new Identifier[64 * 4];
    @Unique private int apex$slot = -1;

    @Inject(
            method =
                    "getArmorTexture(Lnet/minecraft/item/ArmorItem;ZLjava/lang/String;)Lnet/minecraft/resource/Identifier;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$get(
            ArmorItem item, boolean inner, String suffix, CallbackInfoReturnable<Identifier> cir) {
        this.apex$slot = -1;
        if ((suffix != null && !"overlay".equals(suffix))) {
            return;
        }
        final int ord = item.getMaterial().ordinal();
        if (ord >= 64) {
            return;
        }
        final int slot = ord * 4 + (inner ? 2 : 0) + (suffix == null ? 0 : 1);
        final Identifier hit = CACHE[slot];
        if (hit != null) {
            cir.setReturnValue(hit);
            return;
        }
        this.apex$slot = slot;
    }

    @Inject(
            method =
                    "getArmorTexture(Lnet/minecraft/item/ArmorItem;ZLjava/lang/String;)Lnet/minecraft/resource/Identifier;",
            at = @At("RETURN"),
            require = 0)
    private void apex$put(
            ArmorItem item, boolean inner, String suffix, CallbackInfoReturnable<Identifier> cir) {
        final int slot = this.apex$slot;
        if (slot >= 0) {
            CACHE[slot] = cir.getReturnValue();
            this.apex$slot = -1;
        }
    }
}
