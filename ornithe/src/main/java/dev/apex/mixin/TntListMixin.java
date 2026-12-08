package dev.apex.mixin;

import dev.apex.misc.Props;
import net.minecraft.block.Block;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.entity.TntRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TntRenderer.class, priority = 2000)
public abstract class TntListMixin {
    @Redirect(
            method = "render(Lnet/minecraft/entity/PrimedTntEntity;DDDFF)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/render/block/BlockRenderDispatcher;render(Lnet/minecraft/block/state/BlockState;F)V"),
            require = 0)
    private void apex$tnt(BlockRenderDispatcher brd, BlockState state, float brightness) {
        final int q = Math.max(0, Math.min(32, Math.round(brightness * 32.0F)));
        final long key = Props.key(6, (long) Block.serialize(state) << 6 | q);
        if (!Props.replay(key)) {
            brd.render(state, q / 32.0F);
            Props.done();
        }
    }
}
