package dev.apex.mixin;

import dev.apex.misc.Tableau;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PlayerEntity.class)
public abstract class PlayerHolderMixin implements Tableau.Holder {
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
