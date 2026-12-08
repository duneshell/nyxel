package dev.apex.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "io.tythee.GpuTimeCollector", remap = false)
public abstract class ReflexQueryPoolMixin {
    private static java.nio.IntBuffer nyxel$batch;
    private static int nyxel$left;
    private static boolean nyxel$broken;

    @Redirect(
            method = {"startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL15;glGenQueries()I",
                            remap = false))
    private static int nyxel$pooledQuery() {
        if (nyxel$broken) {
            return org.lwjgl.opengl.GL15.glGenQueries();
        }
        try {
            if (nyxel$batch == null) {
                nyxel$batch =
                        java.nio.ByteBuffer.allocateDirect(64 * 4)
                                .order(java.nio.ByteOrder.nativeOrder())
                                .asIntBuffer();
            }
            if (nyxel$left == 0) {
                nyxel$batch.clear();
                org.lwjgl.opengl.GL15.glGenQueries(nyxel$batch);
                nyxel$left = 64;
            }
            final int id = nyxel$batch.get(64 - nyxel$left);
            nyxel$left--;
            if (id != 0) {
                return id;
            }
        } catch (Throwable t) {
            nyxel$broken = true;
        }
        return org.lwjgl.opengl.GL15.glGenQueries();
    }
}
