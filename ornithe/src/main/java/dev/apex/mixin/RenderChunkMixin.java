package dev.apex.mixin;

import dev.apex.misc.RcStamp;
import net.minecraft.client.render.world.RenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderChunk.class)
public abstract class RenderChunkMixin implements RcStamp {
    @Unique
    private long apex$last;
    @Unique
    private boolean apex$deferred;

    @Override
    public long apex$last() {
        return this.apex$last;
    }

    @Override
    public void apex$setLast(long ns) {
        this.apex$last = ns;
    }

    @Override
    public boolean apex$deferred() {
        return this.apex$deferred;
    }

    @Override
    public void apex$setDeferred(boolean b) {
        this.apex$deferred = b;
    }

    @Inject(method = "glTransform()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void apex$noMatrix(CallbackInfo ci) {
        ci.cancel();
    }
}
