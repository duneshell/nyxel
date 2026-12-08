package dev.apex.mixin;

import com.mojang.blaze3d.platform.TextureUtil;
import dev.apex.misc.AnimGpu;
import java.util.List;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TextureAtlasSprite.class, priority = 1500)
public abstract class AnimSpriteMixin {
    @Shadow protected List<int[][]> frames;

    @Shadow protected String name;

    @Unique private AnimGpu.Entry apex$gpu;
    @Unique private byte apex$kind;
    @Unique private dev.apex.terrain.AnimVis.Hold apex$hold;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$gate(CallbackInfo ci) {
        if (this.apex$kind == 0) {
            this.apex$kind = dev.apex.misc.Extras.animKind(this.name);
        }
        if (!dev.apex.misc.Extras.animAllowed(this.apex$kind)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "tick",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/TextureUtil;upload([[IIIIIZZ)V"),
            require = 0)
    private void apex$frame(int[][] data, int w, int h, int x, int y, boolean blur, boolean clamp) {
        if ((this.apex$kind == 1 || this.apex$kind == 2)) {
            if (this.apex$hold == null) {
                this.apex$hold = dev.apex.terrain.AnimVis.hold(this.apex$kind);
            }
            if (!dev.apex.terrain.AnimVis.visible(this.apex$kind)) {
                if (AnimGpu.available() && this.apex$gpu == null) {
                    this.apex$gpu = AnimGpu.create();
                }
                dev.apex.terrain.AnimVis.skip(
                        this.apex$hold, this.frames, this.apex$gpu, data, w, h, x, y, blur, clamp);
                return;
            }
            this.apex$hold.stale = false;
        }
        if (AnimGpu.available()) {
            if (this.apex$gpu == null) {
                this.apex$gpu = AnimGpu.create();
            }
            if (AnimGpu.frame(this.apex$gpu, this.frames, data, w, h, x, y)) {
                return;
            }
        }
        if (!dev.apex.misc.AnimUpload.upload(data, w, h, x, y, blur, clamp)) {
            TextureUtil.upload(data, w, h, x, y, blur, clamp);
        }
    }

    @Redirect(
            method = "animatePrismarine",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/TextureUtil;upload([[IIIIIZZ)V"),
            require = 0)
    private void apex$blend(int[][] data, int w, int h, int x, int y, boolean blur, boolean clamp) {
        if (!dev.apex.misc.AnimUpload.upload(data, w, h, x, y, blur, clamp)) {
            TextureUtil.upload(data, w, h, x, y, blur, clamp);
        }
    }

    @Inject(
            method = {"setFrames", "clearFrames"},
            at = @At("HEAD"),
            require = 0)
    private void apex$release(CallbackInfo ci) {
        if (this.apex$hold != null) {
            dev.apex.terrain.AnimVis.drop(this.apex$hold);
            this.apex$hold = null;
        }
        if (this.apex$gpu != null) {
            AnimGpu.release(this.apex$gpu);
        }
    }
}
