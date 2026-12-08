package dev.apex.mixin;

import com.mojang.blaze3d.platform.TextureUtil;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferInt;
import java.awt.image.SinglePixelPackedSampleModel;
import java.awt.image.WritableRaster;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureUtil.class)
public abstract class TextureUtilMixin {
    private static final int CHUNK = 65536;
    private static int[] apex$pixels = new int[CHUNK];
    private static IntBuffer apex$buffer =
            ByteBuffer.allocateDirect(CHUNK * 4).order(ByteOrder.nativeOrder()).asIntBuffer();

    @Inject(
            method = "readImage(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void apex$read(
            java.io.InputStream in,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<BufferedImage>
                    cir) {
        try {
            BufferedImage ready = dev.apex.misc.TexturePredecode.take();
            if (ready != null) {
                org.apache.commons.io.IOUtils.closeQuietly(in);
                cir.setReturnValue(ready);
                return;
            }
            BufferedImage img = dev.apex.misc.TexturePredecode.decode(in);
            if (img != null) {
                cir.setReturnValue(img);
            }
        } catch (Throwable t) {
        } finally {
            if (cir.isCancelled()) {
                org.apache.commons.io.IOUtils.closeQuietly(in);
            }
        }
    }

    @Inject(method = "upload([[IIIIIZZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$uploadLevels(
            int[][] data,
            int w,
            int h,
            int x,
            int y,
            boolean blur,
            boolean clamp,
            CallbackInfo ci) {
        if (net.minecraft.client.Minecraft.getInstance().world != null
                && dev.apex.misc.AnimUpload.upload(data, w, h, x, y, blur, clamp)) {
            ci.cancel();
        }
    }

    private static final int[][] apex$one = new int[1][];

    @Inject(method = "uploadTexture(I[III)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void apex$uploadTexture(int id, int[] pixels, int w, int h, CallbackInfo ci) {
        if (net.minecraft.client.Minecraft.getInstance().world == null || pixels == null) {
            return;
        }
        com.mojang.blaze3d.platform.GlStateManager.bindTexture(id);
        apex$one[0] = pixels;
        final boolean ok = dev.apex.misc.AnimUpload.upload(apex$one, w, h, 0, 0, false, false);
        apex$one[0] = null;
        if (ok) {
            ci.cancel();
        }
    }

    @Inject(
            method = "upload(Ljava/awt/image/BufferedImage;IIZZ)V",
            at = @At("HEAD"),
            cancellable = true)
    private static void apex$upload(
            BufferedImage image, int xo, int yo, boolean blur, boolean clamp, CallbackInfo ci) {
        final int w = image.getWidth();
        final int h = image.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        final int rows = Math.max(1, CHUNK / w);
        final int need = rows * w;
        if (apex$pixels.length < need) {
            apex$pixels = new int[need];
            apex$buffer =
                    ByteBuffer.allocateDirect(need * 4)
                            .order(ByteOrder.nativeOrder())
                            .asIntBuffer();
        }
        final int[] px = apex$pixels;
        final IntBuffer buf = apex$buffer;

        final int filter = blur ? 9729 : 9728;
        GL11.glTexParameteri(3553, 10241, filter);
        GL11.glTexParameteri(3553, 10240, filter);
        final int wrap = clamp ? 10496 : 10497;
        GL11.glTexParameteri(3553, 10242, wrap);
        GL11.glTexParameteri(3553, 10243, wrap);

        final int[] direct = directArgb(image, w, h);
        for (int row = 0; row < h; row += rows) {
            final int n = Math.min(rows, h - row);
            if (direct != null) {
                System.arraycopy(direct, row * w, px, 0, n * w);
            } else {
                image.getRGB(0, row, w, n, px, 0, w);
            }
            buf.clear();
            buf.put(px, 0, n * w);
            buf.flip();
            GL11.glTexSubImage2D(3553, 0, xo, yo + row, w, n, 32993, 33639, buf);
        }
        ci.cancel();
    }

    private static int[] directArgb(BufferedImage image, int w, int h) {
        if (image.getType() != BufferedImage.TYPE_INT_ARGB) {
            return null;
        }
        WritableRaster r = image.getRaster();
        DataBuffer db = r.getDataBuffer();
        if (!(db instanceof DataBufferInt)
                || db.getNumBanks() != 1
                || db.getOffset() != 0
                || r.getSampleModelTranslateX() != 0
                || r.getSampleModelTranslateY() != 0
                || !(r.getSampleModel() instanceof SinglePixelPackedSampleModel)
                || ((SinglePixelPackedSampleModel) r.getSampleModel()).getScanlineStride() != w) {
            return null;
        }
        int[] data = ((DataBufferInt) db).getData();
        return data.length >= w * h ? data : null;
    }
}
