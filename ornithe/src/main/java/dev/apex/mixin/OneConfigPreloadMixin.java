package dev.apex.mixin;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.locks.LockSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.polyfrost.oneconfig.internal.ClassPreloader", remap = false)
public abstract class OneConfigPreloadMixin {
    private static int nyxel$n;
    private static Method nyxel$raster;
    private static Object nyxel$fonts;

    @Redirect(
            method = "preload",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/lang/Class;forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;"),
            require = 0,
            remap = false)
    private static Class<?> nyxel$forName(String name, boolean init, ClassLoader cl)
            throws ClassNotFoundException {
        nyxel$pace(true);
        return Class.forName(name, init, cl);
    }

    private static long nyxel$worldSince;

    private static void nyxel$pace(boolean cls) {
        for (int guard = 0; guard < 2000; guard++) {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || (mc.world == null && mc.screen == null)) {
                LockSupport.parkNanos(20_000_000L);
                continue;
            }
            if (mc.world != null) {
                final long now = System.nanoTime();
                if (nyxel$worldSince == 0L) {
                    nyxel$worldSince = now;
                }
                if (now - nyxel$worldSince < 25_000_000_000L) {
                    LockSupport.parkNanos(100_000_000L);
                    continue;
                }
                LockSupport.parkNanos(4_000_000L);
                return;
            }
            nyxel$worldSince = 0L;
            if (!cls || (++nyxel$n & 1) == 0) {
                LockSupport.parkNanos(1_000_000L);
            }
            return;
        }
    }

    @Inject(
            method = "prerasterizeGlyphs",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false)
    private static void nyxel$glyphs(CallbackInfo ci) {
        try {
            final Class<?> fonts =
                    Class.forName("org.polyfrost.oneconfig.internal.ui.compose.StbFonts");
            nyxel$fonts = fonts.getField("INSTANCE").get(null);
            nyxel$raster = fonts.getMethod("prerasterize", String.class);
        } catch (Throwable t) {
            return;
        }
        ci.cancel();
        try (InputStream in =
                OneConfigPreloadMixin.class
                        .getClassLoader()
                        .getResourceAsStream("assets/oneconfig/open-glyphs.txt")) {
            if (in == null) {
                return;
            }
            final BufferedReader r =
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty()
                        && Boolean.TRUE.equals(nyxel$raster.invoke(nyxel$fonts, line))) {}
                nyxel$pace(false);
            }
        } catch (Throwable t) {
        }
    }
}
