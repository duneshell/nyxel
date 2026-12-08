package dev.apex.mixin;

import com.google.common.collect.ImmutableTable;
import dev.apex.state.Compact;
import dev.apex.state.StateTable;
import net.minecraft.block.state.BlockState;
import net.minecraft.block.state.property.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.block.state.StateDefinition$BlockStateImpl")
public abstract class BlockStateImplMixin implements Compact.Holder {
    @Shadow private ImmutableTable neighbors;

    @Unique private StateTable apex$table;
    @Unique private int apex$index;

    @Override
    public void apex$attach(StateTable table, int index) {
        this.apex$table = table;
        this.apex$index = index;
    }

    @Override
    public void apex$finish() {
        this.neighbors = null;
    }

    @org.spongepowered.asm.mixin.Unique private static boolean apex$warned;

    @SuppressWarnings({"rawtypes"})
    @Inject(method = "set", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$set(
            Property property, Comparable value, CallbackInfoReturnable<BlockState> cir) {
        StateTable t = this.apex$table;
        if (t == null) {
            return;
        }
        int p = t.propIndex(property);
        if (p < 0) {
            throw new IllegalArgumentException(
                    "Cannot set property " + property + " as it does not exist in this block");
        }
        int vi = t.valueIndex(p, value);
        if (vi < 0) {
            if (!apex$warned) {
                apex$warned = true;
                dev.apex.Apex.LOG.warn(
                        "Block state: {} cannot be {} (not an allowed value); the state is kept instead of crashing",
                        property,
                        value);
            }
            cir.setReturnValue((BlockState) (Object) this);
            return;
        }
        Compact.hits++;
        if (t.currentValueIndex(this.apex$index, p) == vi) {
            cir.setReturnValue((BlockState) (Object) this);
        } else {
            cir.setReturnValue((BlockState) t.with(this.apex$index, p, vi));
        }
    }
}
