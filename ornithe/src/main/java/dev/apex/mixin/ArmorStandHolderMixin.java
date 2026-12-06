package dev.apex.mixin;

import dev.apex.misc.Tableau;
import net.minecraft.entity.living.ArmorStandEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ArmorStandEntity.class)
public abstract class ArmorStandHolderMixin implements Tableau.Holder {
    @Unique
    private Object apex$tableauRec;

    @Override
    public Object apex$tableau() {
        return this.apex$tableauRec;
    }

    @Override
    public void apex$setTableau(Object o) {
        this.apex$tableauRec = o;
    }
}
