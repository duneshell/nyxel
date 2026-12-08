package dev.apex.mixin;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SoundEngine.class)
public abstract class SoundTickMixin {
    @Unique private int apex$polls;

    @Redirect(
            method = "tick()V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Ljava/util/Map;entrySet()Ljava/util/Set;",
                            ordinal = 0))
    private Set<Map.Entry<String, Object>> apex$poll(Map<String, Object> channels) {
        if ((this.apex$polls++ & 3) == 0) {
            return castSet(channels);
        }
        return Collections.emptySet();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Unique
    private static Set<Map.Entry<String, Object>> castSet(Map channels) {
        return channels.entrySet();
    }
}
