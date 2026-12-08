package dev.apex.mixin;

import net.minecraft.client.gui.overlay.DebugOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DebugOverlay.class)
public abstract class DebugGlStringMixin {
    @Unique private static final String[] nyxel$cache = new String[8];
    @Unique private static final int[] nyxel$keys = new int[8];

    @Redirect(
            method = "getSystemInfo",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL11;glGetString(I)Ljava/lang/String;",
                            remap = false))
    private String nyxel$glString(int name) {
        for (int i = 0; i < nyxel$keys.length; i++) {
            if (nyxel$cache[i] != null && nyxel$keys[i] == name) {
                return nyxel$cache[i];
            }
        }
        final String v = org.lwjgl.opengl.GL11.glGetString(name);
        for (int i = 0; i < nyxel$keys.length; i++) {
            if (nyxel$cache[i] == null) {
                nyxel$keys[i] = name;
                nyxel$cache[i] = v == null ? "" : v;
                break;
            }
        }
        return v;
    }
}
