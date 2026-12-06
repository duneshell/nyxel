package dev.apex.mixin;

import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.nio.FloatBuffer;

@Mixin(Camera.class)
public interface CameraMatrixAccessor {
    @Accessor("glFloatBuffer1")
    static FloatBuffer nyxel$modelView() {
        throw new AssertionError();
    }

    @Accessor("glFloatBuffer2")
    static FloatBuffer nyxel$projection() {
        throw new AssertionError();
    }
}
