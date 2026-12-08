package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import dev.apex.misc.Props;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.ItemFrameRenderer;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.resource.ModelIdentifier;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SkullItem;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.map.SavedMapData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemFrameRenderer.class, priority = 2000)
public abstract class ItemFrameRendererMixin extends EntityRenderer<ItemFrameEntity> {
    @Shadow @Final private static Identifier MAP_BACKGROUND_LOCATION;
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ModelIdentifier NORMAL_ITEM_FRAME_LOCATION;
    @Shadow @Final private ModelIdentifier MAP_ITEM_FRAME_LOCATION;
    @Shadow private ItemRenderer itemRenderer;

    private static final java.util.WeakHashMap<ItemFrameEntity, Object[]> MAPS =
            new java.util.WeakHashMap<>();

    protected ItemFrameRendererMixin(EntityRenderDispatcher d) {
        super(d);
    }

    @Shadow
    protected abstract void renderNameTag(ItemFrameEntity frame, double d, double e, double f);

    @Inject(
            method = "render(Lnet/minecraft/entity/decoration/ItemFrameEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$frame(
            ItemFrameEntity fr, double d, double e, double f, float g, float h, CallbackInfo ci) {
        if (dev.apex.misc.Decor.frame(
                fr,
                this.itemRenderer,
                this.minecraft.getBlockRenderDispatcher(),
                this.NORMAL_ITEM_FRAME_LOCATION,
                this.MAP_ITEM_FRAME_LOCATION)) {
            ci.cancel();
            this.renderNameTag(
                    fr,
                    d + fr.direction.getOffsetX() * 0.3F,
                    e - 0.25,
                    f + fr.direction.getOffsetZ() * 0.3F);
            return;
        }
        final ItemStack stack = fr.getItemStackInItemFrame();
        final Item item = stack == null ? null : stack.getItem();
        if (item == Items.COMPASS
                || stack != null
                        && item != Items.FILLED_MAP
                        && (stack.hasEnchantmentGlint()
                                || item instanceof SkullItem
                                || item == Items.BANNER)) {
            return;
        }
        ci.cancel();
        GlStateManager.pushMatrix();
        final BlockPos bp = fr.getBlockPos();
        GlStateManager.translated(
                bp.getX() - fr.x + d + 0.5, bp.getY() - fr.y + e + 0.5, bp.getZ() - fr.z + f + 0.5);
        GlStateManager.rotatef(180.0F - fr.yaw, 0.0F, 1.0F, 0.0F);
        this.dispatcher.textureManager.bind(TextureAtlas.BLOCKS_LOCATION);
        final boolean map = item == Items.FILLED_MAP;
        if (!Props.replay(Props.key(3, map ? 1 : 0))) {
            final BlockRenderDispatcher brd = this.minecraft.getBlockRenderDispatcher();
            final BakedModel model =
                    brd.getModelShaper()
                            .getManager()
                            .getModel(
                                    map
                                            ? this.MAP_ITEM_FRAME_LOCATION
                                            : this.NORMAL_ITEM_FRAME_LOCATION);
            GlStateManager.pushMatrix();
            GlStateManager.translatef(-0.5F, -0.5F, -0.5F);
            brd.getModelRenderer().render(model, 1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.popMatrix();
            Props.done();
        }
        GlStateManager.translatef(0.0F, 0.0F, 0.4375F);
        if (stack != null) {
            this.item(fr, stack, item, map);
        }
        GlStateManager.popMatrix();
        this.renderNameTag(
                fr,
                d + fr.direction.getOffsetX() * 0.3F,
                e - 0.25,
                f + fr.direction.getOffsetZ() * 0.3F);
    }

    private void item(ItemFrameEntity fr, ItemStack frameStack, Item item, boolean map) {
        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        int rot = fr.rotation();
        if (map) {
            rot = rot % 4 * 2;
        }
        GlStateManager.rotatef(rot * 360.0F / 8.0F, 0.0F, 0.0F, 1.0F);
        if (map) {
            this.dispatcher.textureManager.bind(MAP_BACKGROUND_LOCATION);
            GlStateManager.rotatef(180.0F, 0.0F, 0.0F, 1.0F);
            final float s = 0.0078125F;
            GlStateManager.scalef(s, s, s);
            GlStateManager.translatef(-64.0F, -64.0F, 0.0F);
            GlStateManager.translatef(0.0F, 0.0F, -1.0F);
            final SavedMapData data = this.mapData(fr, frameStack);
            if (data != null) {
                this.minecraft.gameRenderer.getMapRenderer().draw(data, true);
            }
        } else {
            final ItemStack one = frameStack.copy();
            one.size = 1;
            final boolean flip = !this.itemRenderer.isGui3d(one) || item instanceof SkullItem;
            GlStateManager.scalef(0.5F, 0.5F, 0.5F);
            if (flip) {
                GlStateManager.rotatef(180.0F, 0.0F, 1.0F, 0.0F);
            }
            final long key =
                    Props.key(
                            4,
                            ((((long) Item.getId(item) * 1000003L + one.getMetadata()) * 1000003L
                                                    + item.getDisplayColor(one, 0))
                                            * 31L
                                    + (flip ? 1 : 0)));
            if (!Props.replay(key)) {
                GlStateManager.pushLightingAttributes();
                Lighting.turnOn();
                this.itemRenderer.renderHeldItem(one, ModelTransformations.Type.FIXED);
                Lighting.turnOff();
                GlStateManager.popAttributes();
                Props.done();
            }
        }
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    private SavedMapData mapData(ItemFrameEntity fr, ItemStack stack) {
        final long now = System.nanoTime();
        final Object[] c = MAPS.get(fr);
        if (c != null
                && c[0] == stack
                && c[2] == (Object) fr.world
                && now - (Long) c[1] < 1_000_000_000L) {
            return (SavedMapData) c[3];
        }
        final SavedMapData data = Items.FILLED_MAP.getSavedMapData(stack, fr.world);
        MAPS.put(fr, new Object[] {stack, now, fr.world, data});
        return data;
    }
}
