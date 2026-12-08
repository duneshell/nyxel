package dev.apex.mixin;

import dev.apex.Apex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "io.tythee.ReflexClient", remap = false)
public abstract class ReflexClientMixin {
    private static long apex$previous;
    private static boolean apex$broken;

    @Redirect(
            method = "syncAfterPresent",
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL11;glFinish()V",
                            remap = false))
    private static void apex$finish() {
        if (apex$broken) {
            org.lwjgl.opengl.GL11.glFinish();
            return;
        }
        try {
            if (dev.apex.gl.FrameFence.on()) {
                dev.apex.gl.FrameFence.awaitPreviousFrame(100_000_000L);
                return;
            }
            long fence = dev.apex.gl.Sync.fence();
            long prev = apex$previous;
            apex$previous = fence;
            if (prev != 0L) {
                dev.apex.gl.Sync.await(prev, true, 100_000_000L);
                dev.apex.gl.Sync.delete(prev);
            } else {
                org.lwjgl.opengl.GL11.glFlush();
            }
        } catch (Throwable t) {
            apex$broken = true;
            Apex.LOG.warn("Fence wait failed, using glFinish again", t);
            org.lwjgl.opengl.GL11.glFinish();
        }
    }
}
