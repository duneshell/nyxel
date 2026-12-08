package dev.apex.mixin;

import dev.apex.gl.QueryHook;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.transformers.TreeTransformer;

public final class QueryHookTransformer<T extends TreeTransformer & IMixinTransformer>
        extends GlHookDelegate<T> {
    QueryHookTransformer(T delegate) {
        this.delegate = delegate;
    }

    @Override
    public byte[] transformClassBytes(String name, String transformedName, byte[] bytecode) {
        byte[] out = super.transformClassBytes(name, transformedName, bytecode);
        try {
            out = QueryHook.rewrite(name, out);
            if (dev.apex.gl.LazyConfig.enabled()) {
                out = dev.apex.gl.LazyRewriter.rewrite(name, out);
            }
        } catch (Throwable t) {
        }
        return out;
    }
}
