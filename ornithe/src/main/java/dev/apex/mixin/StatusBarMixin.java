package dev.apex.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameGui.class)
public abstract class StatusBarMixin extends net.minecraft.client.gui.GuiElement {
    @Unique private int[] apex$q = new int[6 * 96];
    @Unique private int apex$n;

    @Inject(method = "renderStatusBars", at = @At("HEAD"))
    private void apex$begin(net.minecraft.client.render.Window window, CallbackInfo ci) {
        this.apex$n = 0;
    }

    @Redirect(
            method = "renderStatusBars",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/gui/GameGui;drawTexture(IIIIII)V"))
    private void apex$queue(GameGui self, int x, int y, int u, int v, int w, int h) {
        if (dev.apex.misc.GuiEngine.active()) {
            self.drawTexture(x, y, u, v, w, h);
            return;
        }
        if ((this.apex$n + 1) * 6 > this.apex$q.length) {
            this.apex$q = java.util.Arrays.copyOf(this.apex$q, this.apex$q.length * 2);
        }
        int o = this.apex$n++ * 6;
        int[] q = this.apex$q;
        q[o] = x;
        q[o + 1] = y;
        q[o + 2] = u;
        q[o + 3] = v;
        q[o + 4] = w;
        q[o + 5] = h;
    }

    @Inject(method = "renderStatusBars", at = @At("RETURN"))
    private void apex$flush(net.minecraft.client.render.Window window, CallbackInfo ci) {
        int n = this.apex$n;
        if (n == 0) {
            return;
        }
        this.apex$n = 0;
        final float f = 0.00390625F;
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuilder();
        b.begin(7, DefaultVertexFormat.POSITION_TEX);
        int[] q = this.apex$q;
        for (int i = 0, o = 0; i < n; i++, o += 6) {
            int x = q[o], y = q[o + 1], u = q[o + 2], v = q[o + 3], w = q[o + 4], h = q[o + 5];
            b.vertex(x + 0, y + h, this.drawOffset).texture((u + 0) * f, (v + h) * f).nextVertex();
            b.vertex(x + w, y + h, this.drawOffset).texture((u + w) * f, (v + h) * f).nextVertex();
            b.vertex(x + w, y + 0, this.drawOffset).texture((u + w) * f, (v + 0) * f).nextVertex();
            b.vertex(x + 0, y + 0, this.drawOffset).texture((u + 0) * f, (v + 0) * f).nextVertex();
        }
        t.end();
    }
}
