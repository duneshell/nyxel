package dev.apex.mixin;

import dev.apex.state.Compact;
import net.minecraft.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StateDefinition.class)
public abstract class StateDefinitionMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void apex$compact(CallbackInfo ci) {
        StateDefinition self = (StateDefinition) (Object) this;
        Compact.apply(self.properties(), self.all());
    }
}
