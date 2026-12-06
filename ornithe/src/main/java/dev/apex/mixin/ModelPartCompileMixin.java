package dev.apex.mixin;

import dev.apex.misc.StreamVbo;
import net.minecraft.client.render.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
public abstract class ModelPartCompileMixin implements dev.apex.model.PartState {
    @org.spongepowered.asm.mixin.Shadow
    private boolean compiled;

    @org.spongepowered.asm.mixin.Shadow
    protected abstract void compile(float scale);

    @Override
    public boolean apex$compiled() {
        return this.compiled;
    }

    @Override
    public void apex$ensure(float scale) {
        if (!this.compiled) {
            this.compile(scale);
        }
    }

    @Inject(method = "compile(F)V", at = @At("HEAD"), require = 0)
    private void apex$compileBegin(float scale, CallbackInfo ci) {
        dev.apex.misc.StillCache.abort();
        StreamVbo.compileDepth++;
    }

    @Inject(method = "compile(F)V", at = @At("RETURN"), require = 0)
    private void apex$compileEnd(float scale, CallbackInfo ci) {
        if (StreamVbo.compileDepth > 0) {
            StreamVbo.compileDepth--;
        }
    }
}
