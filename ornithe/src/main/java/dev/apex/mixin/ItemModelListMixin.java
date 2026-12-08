package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.misc.StreamVbo;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public abstract class ItemModelListMixin {

    private static final IdentityHashMap<BakedModel, dev.apex.misc.ItemListEntry> MAP =
            new IdentityHashMap<>();
    private static int misses, hits, seenGen;
    private static boolean compiling, dead;
    private static final int LIMIT = 9216;

    @Shadow
    private void render(BakedModel model, int color, ItemStack stack) {}

    @Inject(
            method =
                    "render(Lnet/minecraft/client/resource/model/BakedModel;ILnet/minecraft/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$list(BakedModel model, int color, ItemStack stack, CallbackInfo ci) {
        if (dev.apex.misc.Tableau.capturing && model != null && !compiling) {
            if (dev.apex.misc.Legion.itemQueue(model, color, stack)) {
                ci.cancel();
            } else if (!dev.apex.misc.Tableau.shadowCapturing) {
                dev.apex.misc.Tableau.capMiss++;
            }
            return;
        }
        if (!compiling
                && model != null
                && !dev.apex.misc.StillCache.isOpen()
                && dev.apex.misc.Legion.on()
                && dev.apex.misc.Legion.itemQueue(model, color, stack)) {
            ci.cancel();
            return;
        }
        if ((compiling || dead) || model == null) {
            return;
        }
        if (dev.apex.misc.StillCache.isOpen()) {
            return;
        }
        if (seenGen != dev.apex.misc.Reload.gen) {
            seenGen = dev.apex.misc.Reload.gen;
            this.apex$flush();
            misses = 0;
            hits = 0;
        }
        dev.apex.misc.ItemListEntry e = MAP.get(model);
        if (e == null) {
            if (MAP.size() >= LIMIT) {
                this.apex$flush();
            }
            e = new dev.apex.misc.ItemListEntry();
            MAP.put(model, e);
            misses++;
            if (misses > 4000 && hits < misses * 6L) {
                dead = true;
                this.apex$flush();
                return;
            }
        }
        if (color == -1 && stack != null) {
            if (e.tinted < 0) {
                e.tinted = apex$hasTint(model) ? 1 : 0;
            }
            if (e.tinted == 1) {
                return;
            }
        }
        for (int i = 0; i < e.n; i++) {
            if (e.colors[i] == color) {
                hits++;
                if ((e.vFirst[i] >= 0)
                        && !dev.apex.misc.StillCache.isOpen()
                        && StreamVbo.compileDepth == 0
                        && !StreamVbo.suspended) {
                    dev.apex.misc.ItemVbo.draw(e.vFirst[i], e.vCount[i]);
                } else {
                    GlStateManager.callList(e.lists[i]);
                    GlStateManager.clearColor();
                }
                ci.cancel();
                return;
            }
        }
        if (++e.seen < 2 || e.n >= e.colors.length) {
            return;
        }
        final int id = GL11.glGenLists(1);
        if (id == 0) {
            return;
        }
        dev.apex.misc.StillCache.abort();
        compiling = true;
        StreamVbo.suspended = true;
        try {
            GL11.glNewList(id, 4864);
            try {
                this.render(model, color, stack);
            } finally {
                GL11.glEndList();
            }
        } finally {
            StreamVbo.suspended = false;
            compiling = false;
        }
        e.colors[e.n] = color;
        e.lists[e.n] = id;
        {
            final int[] cnt = new int[1];
            e.vFirst[e.n] = dev.apex.misc.ItemVbo.build(model, color, cnt);
            e.vCount[e.n] = cnt[0];
        }
        e.n++;
        GlStateManager.callList(id);
        GlStateManager.clearColor();
        ci.cancel();
    }

    private static boolean apex$hasTint(BakedModel model) {
        for (Direction d : Direction.values()) {
            if (apex$anyTint(model.getQuads(d))) {
                return true;
            }
        }
        return apex$anyTint(model.getQuads());
    }

    private static boolean apex$anyTint(List<BakedQuad> quads) {
        for (int i = 0, n = quads.size(); i < n; i++) {
            if (quads.get(i).hasTint()) {
                return true;
            }
        }
        return false;
    }

    private void apex$flush() {
        for (dev.apex.misc.ItemListEntry x : MAP.values()) {
            for (int i = 0; i < x.n; i++) {
                GL11.glDeleteLists(x.lists[i], 1);
            }
        }
        MAP.clear();
        dev.apex.misc.ItemVbo.reset();
        dev.apex.misc.StillCache.reset();
    }
}
