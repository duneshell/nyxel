package dev.apex.mixin;

import dev.apex.misc.Hitchless;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextFieldWidget.class)
public abstract class TextFieldLatchMixin {
    @Shadow @Final private TextRenderer textRenderer;
    @Shadow public int x;
    @Shadow public int y;
    @Shadow @Final private int width;
    @Shadow @Final private int height;
    @Shadow private String text;
    @Shadow private int maxLength;
    @Shadow private int focusedTicks;
    @Shadow private boolean hasBorder;
    @Shadow private boolean focused;
    @Shadow private boolean editable;
    @Shadow private int firstCharacterIndex;
    @Shadow private int selectionStart;
    @Shadow private int selectionEnd;
    @Shadow private int editableColor;
    @Shadow private int uneditableColor;
    @Shadow private boolean visible;

    @Unique private int nyxel$savedTicks = Integer.MIN_VALUE;

    @Inject(method = "render()V", require = 0, at = @At("HEAD"))
    private void nyxel$caretBegin(CallbackInfo ci) {
        if (!this.visible || !this.focused || !Hitchless.guiLatch()) {
            return;
        }
        final String all = this.text;
        final int inner = this.hasBorder ? this.width - 8 : this.width;
        final String vis =
                this.textRenderer.trim(
                        all.substring(Math.min(this.firstCharacterIndex, all.length())), inner);
        final int j = this.selectionStart - this.firstCharacterIndex;
        final boolean inView = j >= 0 && j <= vis.length();
        if (!inView) {
            return;
        }
        final int l = this.hasBorder ? this.x + 4 : this.x;
        final int i1 = this.hasBorder ? this.y + (this.height - 8) / 2 : this.y;
        final int color = this.editable ? this.editableColor : this.uneditableColor;
        final int j1 =
                vis.length() > 0 ? l + 1 + this.textRenderer.getWidth(vis.substring(0, j)) : l;
        final boolean bar = this.selectionStart < all.length() || all.length() >= this.maxLength;
        final int k1 = bar ? j1 - 1 : j1;
        final boolean echo = !bar && this.editable && this.selectionStart == this.selectionEnd;
        if (Hitchless.field(this, this.textRenderer, k1, i1, bar, echo, color, l + inner)) {
            this.nyxel$savedTicks = this.focusedTicks;
            this.focusedTicks = 6;
        }
    }

    @Inject(method = "render()V", require = 0, at = @At("RETURN"))
    private void nyxel$caretEnd(CallbackInfo ci) {
        if (this.nyxel$savedTicks != Integer.MIN_VALUE) {
            this.focusedTicks = this.nyxel$savedTicks;
            this.nyxel$savedTicks = Integer.MIN_VALUE;
        }
    }
}
