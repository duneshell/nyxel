package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.font.FontBatch;
import dev.apex.misc.FillBatch;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.gui.chat.ChatMessage;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatGui.class)
public abstract class ChatGuiMixin extends GuiElement {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private List<ChatMessage> trimmedMessages;
    @Shadow private int scroll;
    @Shadow private boolean hasNewMessagesSinceScroll;

    @Shadow
    public abstract boolean isChatFocused();

    @Shadow
    public abstract int getWidth();

    @Shadow
    public abstract float getChatScale();

    @Shadow
    public abstract int getVisibleLineCount();

    @Unique
    private final IdentityHashMap<ChatMessage, String> apex$formatted = new IdentityHashMap<>();

    @Unique private final FillBatch apex$fills = new FillBatch();
    @Unique private String[] apex$texts = new String[64];
    @Unique private int[] apex$ty = new int[64];
    @Unique private int[] apex$tc = new int[64];

    @Unique private boolean apex$cValid;
    @Unique
    private int apex$cTicks,
            apex$cScroll,
            apex$cSize,
            apex$cLines,
            apex$cWidth,
            apex$cOpacity,
            apex$cScale,
            apex$cGen,
            apex$cShown,
            apex$cTexts;
    @Unique private boolean apex$cFocused, apex$cUnicode;
    @Unique private Object apex$cFirst;
    @Unique private int[] apex$cFills;
    @Unique private FontBatch.Mesh apex$cMesh;

    @Inject(method = "render(I)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$render(int ticks, CallbackInfo ci) {
        if (!FontBatch.usable()) {
            return;
        }
        ci.cancel();
        if (this.minecraft.options.chatVisibility == PlayerEntity.ChatVisibility.HIDDEN) {
            return;
        }
        int lines = this.getVisibleLineCount();
        boolean focused = false;
        int shown = 0;
        int total = this.trimmedMessages.size();
        float opacity = this.minecraft.options.chatOpacity * 0.9F + 0.1F;
        if (total <= 0) {
            return;
        }
        if (this.isChatFocused()) {
            focused = true;
        }
        float scale = this.getChatScale();
        int width = MathHelper.ceil(this.getWidth() / scale);
        GlStateManager.pushMatrix();
        GlStateManager.translatef(2.0F, 20.0F, 0.0F);
        GlStateManager.scalef(scale, scale, 1.0F);

        final Object first =
                this.scroll < this.trimmedMessages.size()
                        ? this.trimmedMessages.get(this.scroll)
                        : null;
        final int tickKey = focused ? 0 : ticks;
        final int opacityBits = Float.floatToIntBits(opacity);
        final int scaleBits = Float.floatToIntBits(scale);
        final boolean unicode = this.minecraft.textRenderer.getUnicode();
        boolean hit = false;
        if (this.apex$cValid
                && this.apex$cTicks == tickKey
                && this.apex$cScroll == this.scroll
                && this.apex$cSize == total
                && this.apex$cLines == lines
                && this.apex$cWidth == width
                && this.apex$cOpacity == opacityBits
                && this.apex$cScale == scaleBits
                && this.apex$cGen == FontBatch.generation
                && this.apex$cFocused == focused
                && this.apex$cUnicode == unicode
                && this.apex$cFirst == first
                && (this.apex$cTexts == 0 || FontBatch.canReplay(this.apex$cMesh))) {
            hit = true;
            shown = this.apex$cShown;
            this.apex$fills.addAll(this.apex$cFills);
            this.apex$fills.flush();
            if (this.apex$cTexts > 0) {
                GlStateManager.enableBlend();
                FontBatch.replay(this.apex$cMesh);
                GlStateManager.disableAlphaTest();
                GlStateManager.disableBlend();
            }
        }

        int texts = 0;
        if (!hit) {
            this.apex$cValid = false;
            if (this.apex$formatted.size() > 1536) {
                this.apex$formatted.clear();
            }
            for (int n = 0; n + this.scroll < this.trimmedMessages.size() && n < lines; n++) {
                ChatMessage message = this.trimmedMessages.get(n + this.scroll);
                if (message == null) {
                    continue;
                }
                int age = ticks - message.getTimeOfCreation();
                if (age < 200 || focused) {
                    double d = age / 200.0;
                    d = 1.0 - d;
                    d *= 10.0;
                    d = MathHelper.clamp(d, 0.0, 1.0);
                    d *= d;
                    int p = (int) (255.0 * d);
                    if (focused) {
                        p = 255;
                    }
                    p = (int) (p * opacity);
                    shown++;
                    if (p > 3) {
                        int y = -n * 9;
                        this.apex$fills.add(0, y - 9, width + 4, y, p / 2 << 24);
                        String s = this.apex$formatted.get(message);
                        if (s == null) {
                            s = message.getText().getFormattedString();
                            this.apex$formatted.put(message, s);
                        }
                        if (texts == this.apex$texts.length) {
                            this.apex$texts = java.util.Arrays.copyOf(this.apex$texts, texts * 2);
                            this.apex$ty = java.util.Arrays.copyOf(this.apex$ty, texts * 2);
                            this.apex$tc = java.util.Arrays.copyOf(this.apex$tc, texts * 2);
                        }
                        this.apex$texts[texts] = s;
                        this.apex$ty[texts] = y - 8;
                        this.apex$tc[texts] = 16777215 + (p << 24);
                        texts++;
                    }
                }
            }

            final int[] fillCopy = this.apex$fills.snapshot();
            this.apex$fills.flush();
            FontBatch.Mesh mesh = null;
            if (texts > 0) {
                GlStateManager.enableBlend();
                FontBatch.startRecording();
                FontBatch.holdBegin();
                try {
                    for (int i = 0; i < texts; i++) {
                        this.minecraft.textRenderer.drawWithShadow(
                                this.apex$texts[i], 0, this.apex$ty[i], this.apex$tc[i]);
                        this.apex$texts[i] = null;
                    }
                } finally {
                    FontBatch.holdEnd();
                    mesh = FontBatch.stopRecording();
                }
                GlStateManager.disableAlphaTest();
                GlStateManager.disableBlend();
            }
            if ((texts == 0 || mesh != null)) {
                this.apex$cValid = true;
                this.apex$cTicks = tickKey;
                this.apex$cScroll = this.scroll;
                this.apex$cSize = total;
                this.apex$cLines = lines;
                this.apex$cWidth = width;
                this.apex$cOpacity = opacityBits;
                this.apex$cScale = scaleBits;
                this.apex$cGen = FontBatch.generation;
                this.apex$cFocused = focused;
                this.apex$cUnicode = unicode;
                this.apex$cFirst = first;
                this.apex$cShown = shown;
                this.apex$cTexts = texts;
                this.apex$cFills = fillCopy;
                this.apex$cMesh = mesh;
            }
        }

        if (focused) {
            int fh = this.minecraft.textRenderer.fontHeight;
            GlStateManager.translatef(-3.0F, 0.0F, 0.0F);
            int s = total * fh + total;
            int o = shown * fh + shown;
            int t = this.scroll * o / total;
            int u = o * o / s;
            if (s != o) {
                int a = t > 0 ? 170 : 96;
                int c = this.hasNewMessagesSinceScroll ? 13382451 : 3355562;
                GuiElement.fill(0, -t, 2, -t - u, c + (a << 24));
                GuiElement.fill(2, -t, 1, -t - u, 13421772 + (a << 24));
            }
        }
        GlStateManager.popMatrix();
    }
}
