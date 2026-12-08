package dev.apex.misc;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.Map;
import net.minecraft.resource.Identifier;

public final class SkullCache {
    public static final class Texs {
        public final Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> map;
        public final int tick;

        public Texs(Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> map, int tick) {
            this.map = map;
            this.tick = tick;
        }
    }

    public static final class Ident {
        public final Identifier id;
        public final int tick;

        public Ident(Identifier id, int tick) {
            this.id = id;
            this.tick = tick;
        }
    }
}
