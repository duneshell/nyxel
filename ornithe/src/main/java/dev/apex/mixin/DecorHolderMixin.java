package dev.apex.mixin;

import dev.apex.misc.DecorHolder;
import net.minecraft.entity.decoration.DecorationEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(DecorationEntity.class)
public abstract class DecorHolderMixin implements DecorHolder {
    private Object apex$rec;

    @Override
    public Object apex$rec() {
        return this.apex$rec;
    }

    @Override
    public void apex$setRec(Object rec) {
        this.apex$rec = rec;
    }
}
