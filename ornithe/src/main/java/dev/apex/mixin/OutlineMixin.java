package dev.apex.mixin;

import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.util.math.Box;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class OutlineMixin {
    private static final java.nio.FloatBuffer APEX_OUT =
            org.lwjgl.BufferUtils.createFloatBuffer(72);

    @Inject(
            method = "renderOutlineShape(Lnet/minecraft/util/math/Box;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void apex$outline(Box box, CallbackInfo ci) {
        ci.cancel();
        final java.nio.FloatBuffer f = APEX_OUT;
        final float x0 = (float) box.minX,
                y0 = (float) box.minY,
                z0 = (float) box.minZ,
                x1 = (float) box.maxX,
                y1 = (float) box.maxY,
                z1 = (float) box.maxZ;
        f.clear();
        f.put(x0).put(y0).put(z0).put(x1).put(y0).put(z0);
        f.put(x1).put(y0).put(z0).put(x1).put(y0).put(z1);
        f.put(x1).put(y0).put(z1).put(x0).put(y0).put(z1);
        f.put(x0).put(y0).put(z1).put(x0).put(y0).put(z0);
        f.put(x0).put(y1).put(z0).put(x1).put(y1).put(z0);
        f.put(x1).put(y1).put(z0).put(x1).put(y1).put(z1);
        f.put(x1).put(y1).put(z1).put(x0).put(y1).put(z1);
        f.put(x0).put(y1).put(z1).put(x0).put(y1).put(z0);
        f.put(x0).put(y0).put(z0).put(x0).put(y1).put(z0);
        f.put(x1).put(y0).put(z0).put(x1).put(y1).put(z0);
        f.put(x1).put(y0).put(z1).put(x1).put(y1).put(z1);
        f.put(x0).put(y0).put(z1).put(x0).put(y1).put(z1);
        f.flip();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glVertexPointer(3, 0, f);
        GL11.glDrawArrays(GL11.GL_LINES, 0, 24);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
    }
}
