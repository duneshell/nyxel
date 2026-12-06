package dev.apex.mixin;

import dev.apex.misc.NetGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameGui.class)
public abstract class NetGraphMixin {
    @Inject(method = "render(F)V", at = @At("TAIL"), require = 0)
    private void nyxel$graph(float t, CallbackInfo ci) {
        NetGraph.draw(Minecraft.getInstance());
    }
}
