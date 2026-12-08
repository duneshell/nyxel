package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.cull.BeLight;
import dev.apex.cull.CullEngine;
import dev.apex.cull.Cullable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Shadow public double cameraX;
    @Shadow public double cameraY;
    @Shadow public double cameraZ;
    @Shadow public World world;

    @Shadow
    public abstract void render(
            BlockEntity blockEntity, double d, double e, double f, float g, int i);

    @Unique private int apex$ticksSeen;

    @Inject(
            method = "render(Lnet/minecraft/block/entity/BlockEntity;FI)V",
            at = @At("HEAD"),
            cancellable = true)
    private void apex$render(
            BlockEntity te, float partialTicks, int destroyStage, CallbackInfo ci) {
        if (destroyStage < 0
                && CullEngine.I.isActive()
                && ((Cullable) (Object) te).apex$isCulled()) {
            ci.cancel();
            return;
        }
        if ((destroyStage >= 0) || !(te instanceof BeLight)) {
            return;
        }
        ci.cancel();
        BlockPos pos = te.getPos();
        int bx = pos.getX(), by = pos.getY(), bz = pos.getZ();
        double g = bx + 0.5 - this.cameraX;
        double h = by + 0.5 - this.cameraY;
        double i = bz + 0.5 - this.cameraZ;
        if (g * g + h * h + i * i >= te.getSquaredViewDistance()) {
            return;
        }
        BeLight bl = (BeLight) te;
        final int now = dev.apex.Apex.tick;
        final int stamp = bl.apex$lightStamp();
        int light;
        if (stamp >= 0 && now >= stamp && now - stamp < 4) {
            light = bl.apex$lightValue();
        } else {
            light = this.world.getLightColor(pos, 0);
            bl.apex$setLight(now, light);
        }
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, (light % 65536) / 1.0F, (light / 65536) / 1.0F);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.render(
                te,
                bx - BlockEntityRenderDispatcher.offsetX,
                by - BlockEntityRenderDispatcher.offsetY,
                bz - BlockEntityRenderDispatcher.offsetZ,
                partialTicks,
                destroyStage);
    }
}
