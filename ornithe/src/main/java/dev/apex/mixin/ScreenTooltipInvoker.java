package dev.apex.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Screen.class)
public interface ScreenTooltipInvoker {
    @Invoker("renderTooltip")
    void nyxel$tooltip(ItemStack stack, int x, int y);
}
