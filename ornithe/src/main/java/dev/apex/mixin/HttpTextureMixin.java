package dev.apex.mixin;

import dev.apex.misc.SkinAsync;
import dev.apex.misc.SkinFast;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import net.minecraft.client.render.texture.HttpImageProcessor;
import net.minecraft.client.render.texture.HttpTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(HttpTexture.class)
public abstract class HttpTextureMixin {
    @Shadow private HttpImageProcessor processor;
    @Shadow private BufferedImage image;

    @Shadow
    public abstract void setImage(BufferedImage img);

    @Shadow
    protected abstract void download();

    @Unique private boolean apex$async;

    @Redirect(
            method = "load",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljavax/imageio/ImageIO;read(Ljava/io/File;)Ljava/awt/image/BufferedImage;"))
    private BufferedImage apex$read(File file) throws IOException {
        return SkinFast.read(file);
    }

    @Redirect(
            method = "load",
            require = 0,
            at = @At(value = "INVOKE", target = "Ljava/io/File;isFile()Z"))
    private boolean apex$cached(File file) {
        apex$async = true;
        final HttpImageProcessor proc = this.processor;
        SkinAsync.submit(
                () -> {
                    if (!file.isFile()) {
                        return null;
                    }
                    final BufferedImage raw = SkinFast.read(file);
                    if (raw == null) {
                        throw new IOException("unreadable skin cache file");
                    }
                    return proc != null ? proc.process(raw) : raw;
                },
                img -> {
                    if (img == null) {
                        this.download();
                    } else if (proc != null) {
                        this.setImage(img);
                    } else {
                        this.image = img;
                    }
                },
                () -> this.download());
        return false;
    }

    @Redirect(
            method = "load",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/texture/HttpTexture;download()V"))
    private void apex$noDownload(HttpTexture self) {
        if (apex$async) {
            apex$async = false;
            return;
        }
        this.download();
    }
}
