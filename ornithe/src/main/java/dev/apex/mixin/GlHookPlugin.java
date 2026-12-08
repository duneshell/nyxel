package dev.apex.mixin;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.transformers.TreeTransformer;

@SuppressWarnings("unused")
public class GlHookPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = Logger.getLogger("nyxel");

    private static boolean installed;

    static {
        install();
    }

    public static synchronized boolean install() {
        if (installed) {
            return true;
        }
        try {
            final ClassLoader knot = GlHookPlugin.class.getClassLoader();
            final Field delegateField = knot.getClass().getDeclaredField("delegate");
            delegateField.setAccessible(true);
            final Object delegate = delegateField.get(knot);
            if (delegate == null) {
                return false;
            }
            final Field transformerField = delegate.getClass().getDeclaredField("mixinTransformer");
            transformerField.setAccessible(true);
            final Object current = transformerField.get(delegate);
            if (current == null) {
                return false;
            }
            if (current instanceof GlHookDelegate) {
                installed = true;
                return true;
            }
            transformerField.set(delegate, new QueryHookTransformer((TreeTransformer) current));
            installed = true;
            return true;
        } catch (Throwable t) {
            LOG.log(
                    Level.WARNING,
                    "GL thread: class hook could not be installed, the GL thread stays off",
                    t);
            installed = true;
            return false;
        }
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(
            String targetClassName,
            ClassNode targetClass,
            String mixinClassName,
            IMixinInfo mixinInfo) {}

    @Override
    public void postApply(
            String targetClassName,
            ClassNode targetClass,
            String mixinClassName,
            IMixinInfo mixinInfo) {}
}
