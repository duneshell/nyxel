package dev.apex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apex.misc.Hitchless;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.inventory.menu.InventoryMenuScreen;
import net.minecraft.inventory.menu.InventoryMenu;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryMenuScreen.class)
public abstract class GuiLatchMixin extends Screen {
    @Shadow protected int x;
    @Shadow protected int y;
    @Shadow public InventoryMenu menu;

    @Inject(method = "render(IIF)V", require = 0, at = @At("HEAD"))
    private void nyxel$guiBegin(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        Hitchless.guiBegin(this, this.menu, this.x, this.y, mouseX, mouseY);
    }

    @WrapOperation(
            method = "render(IIF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/screen/inventory/menu/InventoryMenuScreen;fillGradient(IIIIII)V"))
    private void nyxel$hover(
            InventoryMenuScreen self,
            int x0,
            int y0,
            int x1,
            int y1,
            int c0,
            int c1,
            Operation<Void> op) {
        if (c0 == -2130706433
                && c1 == -2130706433
                && x1 - x0 == 16
                && y1 - y0 == 16
                && Hitchless.guiLatch()) {
            return;
        }
        op.call(self, x0, y0, x1, y1, c0, c1);
    }

    @WrapOperation(
            method = "render(IIF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/screen/inventory/menu/InventoryMenuScreen;renderTooltip(Lnet/minecraft/item/ItemStack;II)V"))
    private void nyxel$tooltip(
            InventoryMenuScreen self, ItemStack stack, int mx, int my, Operation<Void> op) {
        if (!Hitchless.tooltipShown(stack)) {
            op.call(self, stack, mx, my);
        }
    }

    @WrapOperation(
            method = "render(IIF)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 0,
                            target =
                                    "Lnet/minecraft/client/gui/screen/inventory/menu/InventoryMenuScreen;drawItem(Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V"))
    private void nyxel$held(
            InventoryMenuScreen self,
            ItemStack stack,
            int ix,
            int iy,
            String text,
            Operation<Void> op) {
        if (!Hitchless.cursorItem(
                ix, iy, this.x, this.y, () -> op.call(self, stack, ix, iy, text))) {
            op.call(self, stack, ix, iy, text);
        }
    }
}
