package dev.apex.mixin;

import java.util.List;
import net.minecraft.client.render.TextRenderUtils;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.block.entity.SignRenderer;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignRenderer.class)
public abstract class SignRendererMixin {
    private static final int SLOTS = 65536;
    private static final Text[] keyText = new Text[SLOTS];
    private static final TextRenderer[] keyFont = new TextRenderer[SLOTS];
    private static final int[] keyWidth = new int[SLOTS];
    private static final boolean[] keyA = new boolean[SLOTS];
    private static final boolean[] keyB = new boolean[SLOTS];

    @SuppressWarnings("unchecked")
    private static final List<Text>[] value = new List[SLOTS];

    @Redirect(
            method = "render",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/TextRenderUtils;wrapText(Lnet/minecraft/text/Text;ILnet/minecraft/client/render/TextRenderer;ZZ)Ljava/util/List;"))
    private List<Text> apex$wrap(Text text, int width, TextRenderer font, boolean a, boolean b) {
        if (text == null) {
            return TextRenderUtils.wrapText(text, width, font, a, b);
        }
        int slot = (System.identityHashCode(text) * 31 + width) & (SLOTS - 1);
        if (keyText[slot] == text
                && keyFont[slot] == font
                && keyWidth[slot] == width
                && keyA[slot] == a
                && keyB[slot] == b) {
            return value[slot];
        }
        List<Text> result = TextRenderUtils.wrapText(text, width, font, a, b);
        keyText[slot] = text;
        keyFont[slot] = font;
        keyWidth[slot] = width;
        keyA[slot] = a;
        keyB[slot] = b;
        value[slot] = result;
        return result;
    }

    private static final Text[] fmtKey = new Text[SLOTS];
    private static final String[] fmtValue = new String[SLOTS];

    @Redirect(
            method = "render",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
    private String apex$format(Text text) {
        if (text == null) {
            return text.getFormattedString();
        }
        int slot = System.identityHashCode(text) & (SLOTS - 1);
        if (fmtKey[slot] == text) {
            return fmtValue[slot];
        }
        String result = text.getFormattedString();
        fmtKey[slot] = text;
        fmtValue[slot] = result;
        return result;
    }

    @Inject(
            method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GlStateManager;depthMask(Z)V",
                            ordinal = 0))
    private void apex$linesBegin(
            net.minecraft.block.entity.SignBlockEntity sign,
            double d,
            double e,
            double f,
            float g,
            int i,
            CallbackInfo ci) {
        dev.apex.font.FontBatch.holdBegin();
    }

    @Inject(
            method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/platform/GlStateManager;depthMask(Z)V",
                            ordinal = 1))
    private void apex$linesEnd(
            net.minecraft.block.entity.SignBlockEntity sign,
            double d,
            double e,
            double f,
            float g,
            int i,
            CallbackInfo ci) {
        dev.apex.font.FontBatch.holdEnd();
    }

    private boolean apex$recording;

    @Inject(
            method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V",
            require = 0,
            at = @At("HEAD"),
            cancellable = true)
    private void apex$signList(
            net.minecraft.block.entity.SignBlockEntity sign,
            double d,
            double e,
            double f,
            float g,
            int stage,
            CallbackInfo ci) {
        if ((apex$recording || stage >= 0)
                || dev.apex.misc.StillCache.isOpen()
                || sign.currentRow >= 0) {
            return;
        }
        long key = 0x51619L;
        key = key * 1_000_003L + System.identityHashCode(sign.getBlock());
        key = key * 1_000_003L + sign.getBlockMetadata();
        key =
                key * 1_000_003L
                        + System.identityHashCode(((SignRenderer) (Object) this).getTextRenderer());
        for (int n = 0; n < sign.lines.length; n++) {
            key = key * 1_000_003L + System.identityHashCode(sign.lines[n]);
        }
        com.mojang.blaze3d.platform.GlStateManager.pushMatrix();
        com.mojang.blaze3d.platform.GlStateManager.translatef((float) d, (float) e, (float) f);
        try {
            if (dev.apex.misc.StillCache.shape(key)) {
                ci.cancel();
                return;
            }
            if (dev.apex.misc.StillCache.isOpen()) {
                apex$recording = true;
                try {
                    ((SignRenderer) (Object) this).render(sign, 0.0, 0.0, 0.0, g, stage);
                } finally {
                    apex$recording = false;
                    dev.apex.misc.StillCache.end();
                }
                ci.cancel();
            }
        } finally {
            com.mojang.blaze3d.platform.GlStateManager.popMatrix();
        }
    }
}
