package dev.apex.mixin;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.apex.misc.StreamVbo;
import java.nio.ByteBuffer;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BufferUploader.class, priority = 1500)
public abstract class BufferUploaderMixin {
    @Inject(method = "end", at = @At("HEAD"), cancellable = true)
    private void apex$end(BufferBuilder builder, CallbackInfo ci) {
        if (dev.apex.misc.Decor.swallow) {
            builder.clear();
            ci.cancel();
            return;
        }
        if (dev.apex.misc.HitchShadow.litOn) {
            dev.apex.misc.HitchShadow.litBatch(builder);
        }
        if (dev.apex.misc.Tableau.capturing
                && !dev.apex.misc.NameCache.inLabel
                && !dev.apex.gl.LazyState.compiling()) {
            if (dev.apex.misc.Tableau.shadowCapturing) {
                dev.apex.misc.HitchShadow.recordBuilder(builder);
            } else {
                if (dev.apex.misc.Tableau.capMiss++ == 0 && dev.apex.misc.Tableau.capWhy == null) {
                    dev.apex.misc.Tableau.capWhy =
                            java.lang.StackWalker.getInstance()
                                    .walk(
                                            w ->
                                                    w.skip(1)
                                                            .limit(7)
                                                            .map(
                                                                    f ->
                                                                            f.getClassName()
                                                                                            .replaceAll(
                                                                                                    ".*\\.",
                                                                                                    "")
                                                                                    + "."
                                                                                    + f
                                                                                            .getMethodName())
                                                            .collect(
                                                                    java.util.stream.Collectors
                                                                            .joining(" < ")));
                }
            }
        }
        dev.apex.misc.GuiEngine.flush();
        if (dev.apex.gl.LazyDraw.take(builder)) {
            builder.clear();
            ci.cancel();
            return;
        }
        final int count = builder.getVertexCount();
        if (count <= 0) {
            return;
        }
        final VertexFormat format = builder.getFormat();
        final int stride = format.getVertexSize();
        final ByteBuffer data = builder.getBuffer();
        {
            final int first = dev.apex.misc.ImmediateVao.begin(format, data, count);
            if (first >= 0) {
                final boolean color;
                try {
                    GL11.glDrawArrays(builder.getDrawMode(), first, count);
                } finally {
                    color = dev.apex.misc.ImmediateVao.lastHasColor;
                    dev.apex.misc.ImmediateVao.end();
                }
                if (color) {
                    GlStateManager.clearColor();
                }
                builder.clear();
                ci.cancel();
                return;
            }
        }
        final int base = StreamVbo.begin(data, count * stride);
        if (base < 0) {
            return;
        }
        final List<VertexFormatElement> list = format.getElements();
        try {
            for (int j = 0; j < list.size(); j++) {
                final VertexFormatElement e = list.get(j);
                final int type = e.getType().getGlCode();
                final long off = base + format.getOffset(j);
                final VertexFormatElement.Usage u = e.getUsage();
                if (u == VertexFormatElement.Usage.POSITION) {
                    GL11.glVertexPointer(e.getCount(), type, stride, off);
                    GL11.glEnableClientState(32884);
                } else if (u == VertexFormatElement.Usage.UV) {
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0 + e.getIndex());
                    GL11.glTexCoordPointer(e.getCount(), type, stride, off);
                    GL11.glEnableClientState(32888);
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0);
                } else if (u == VertexFormatElement.Usage.COLOR) {
                    GL11.glColorPointer(e.getCount(), type, stride, off);
                    GL11.glEnableClientState(32886);
                } else if (u == VertexFormatElement.Usage.NORMAL) {
                    GL11.glNormalPointer(type, stride, off);
                    GL11.glEnableClientState(32885);
                }
            }
            GL11.glDrawArrays(builder.getDrawMode(), 0, count);
        } finally {
            for (int j = 0, m = list.size(); j < m; j++) {
                final VertexFormatElement e = list.get(j);
                final VertexFormatElement.Usage u = e.getUsage();
                if (u == VertexFormatElement.Usage.POSITION) {
                    GL11.glDisableClientState(32884);
                } else if (u == VertexFormatElement.Usage.UV) {
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0 + e.getIndex());
                    GL11.glDisableClientState(32888);
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0);
                } else if (u == VertexFormatElement.Usage.COLOR) {
                    GL11.glDisableClientState(32886);
                    GlStateManager.clearColor();
                } else if (u == VertexFormatElement.Usage.NORMAL) {
                    GL11.glDisableClientState(32885);
                }
            }
            StreamVbo.end();
        }
        builder.clear();
        ci.cancel();
    }
}
