package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import java.util.HashMap;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.FallingBlockRenderer;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FallingBlockRenderer.class, priority = 2000)
public abstract class FallingBlockListMixin extends EntityRenderer<FallingBlockEntity> {
    private static final HashMap<Integer, Integer> LISTS = new HashMap<>();
    private static final BlockPos.Mutable POS = new BlockPos.Mutable();
    private static long lastNs;
    private static int seenGen;
    private static int burst;

    protected FallingBlockListMixin(EntityRenderDispatcher d) {
        super(d);
    }

    @Inject(
            method = "render(Lnet/minecraft/entity/FallingBlockEntity;DDDFF)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$list(
            FallingBlockEntity e, double d, double y, double f, float g, float h, CallbackInfo ci) {
        final BlockState state = e.getBlock();
        if (state == null) {
            return;
        }
        final Block block = state.getBlock();
        if (block.getRenderType() != 3) {
            return;
        }
        if (seenGen != dev.apex.misc.Reload.gen) {
            seenGen = dev.apex.misc.Reload.gen;
            for (Integer l : LISTS.values()) {
                if (l != 0) {
                    GL11.glDeleteLists(l, 1);
                }
            }
            LISTS.clear();
        }
        final World world = e.getWorld();
        POS.set(MathHelperFloor(e.x), MathHelperFloor(e.y), MathHelperFloor(e.z));
        if (state == world.getBlockState(POS)) {
            return;
        }
        final int id = Block.serialize(state);
        Integer li = LISTS.get(id);
        if (li == null) {
            li = build(state, block, world);
            LISTS.put(id, li);
        }
        if (li == 0) {
            return;
        }
        int[] lg = LEG.get(id);
        if (lg == null) {
            lg = buildLegion(state, block, world);
            LEG.put(id, lg);
        }
        if (lg.length > 0 && dev.apex.misc.Legion.on()) {
            this.bindTexture(TextureAtlas.BLOCKS_LOCATION);
            GlStateManager.pushMatrix();
            GlStateManager.translatef((float) d, (float) y, (float) f);
            GlStateManager.disableLighting();
            final boolean took = dev.apex.misc.Legion.colouredQueue(lg);
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
            if (took) {
                final long t = System.nanoTime();
                if (t - lastNs > 3_000_000L) {
                    burst = 0;
                }
                lastNs = t;
                this.shadowSize = ++burst <= 16 ? 0.5F : 0.0F;
                if (this.shadowSize > 0.0F) {
                    super.render(e, d, y, f, g, h);
                }
                ci.cancel();
                return;
            }
        }
        ci.cancel();
        final long now = System.nanoTime();
        if (now - lastNs > 3_000_000L) {
            burst = 0;
        }
        lastNs = now;
        this.shadowSize = ++burst <= 16 ? 0.5F : 0.0F;
        this.bindTexture(TextureAtlas.BLOCKS_LOCATION);
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) d, (float) y, (float) f);
        GlStateManager.disableLighting();
        GL11.glCallList(li);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
        if (this.shadowSize > 0.0F) {
            super.render(e, d, y, f, g, h);
        }
    }

    private static int MathHelperFloor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static final HashMap<Integer, int[]> LEG = new HashMap<>();

    private static int[] buildLegion(BlockState state, Block block, World world) {
        final BlockRenderDispatcher brd = Minecraft.getInstance().getBlockRenderDispatcher();
        final BakedModel model = brd.getModel(state, world, null);
        final java.util.ArrayList<BakedQuad> all = new java.util.ArrayList<>();
        for (Direction dir : Direction.values()) {
            all.addAll(model.getQuads(dir));
        }
        all.addAll(model.getQuads());
        if (all.isEmpty() || all.size() > 256) {
            return new int[0];
        }
        final float[] p = new float[all.size() * 32];
        final int[] col = new int[all.size() * 4];
        for (int q = 0; q < all.size(); q++) {
            final BakedQuad bq = all.get(q);
            final int[] v = bq.getVertices();
            final int stride = v.length / 4;
            final int f = bq.getFace().getId();
            for (int k = 0; k < 4; k++) {
                final int o = k * stride, w = q * 32 + k * 8;
                p[w] = Float.intBitsToFloat(v[o]) - 0.5F;
                p[w + 1] = Float.intBitsToFloat(v[o + 1]);
                p[w + 2] = Float.intBitsToFloat(v[o + 2]) - 0.5F;
                p[w + 3] = Float.intBitsToFloat(v[o + 4]);
                p[w + 4] = Float.intBitsToFloat(v[o + 5]);
                p[w + 5] = dev.apex.misc.AoMath.DX[f];
                p[w + 6] = dev.apex.misc.AoMath.DY[f];
                p[w + 7] = dev.apex.misc.AoMath.DZ[f];
                col[q * 4 + k] = v[o + 3];
            }
        }
        return dev.apex.misc.Legion.colouredMesh(p, col);
    }

    private static int build(BlockState state, Block block, World world) {
        if (block.getOffsetType() != Block.OffsetType.NONE) {
            return 0;
        }
        final BlockRenderDispatcher brd = Minecraft.getInstance().getBlockRenderDispatcher();
        final BakedModel model = brd.getModel(state, world, null);
        if (model == null) {
            return 0;
        }
        int n = 0;
        for (Direction dir : Direction.values()) {
            final List<BakedQuad> l = model.getQuads(dir);
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).hasTint()) {
                    return 0;
                }
            }
            n += l.size();
        }
        final List<BakedQuad> gen = model.getQuads();
        for (int i = 0; i < gen.size(); i++) {
            if (gen.get(i).hasTint()) {
                return 0;
            }
        }
        n += gen.size();
        if (n == 0) {
            return 0;
        }
        final int list = GL11.glGenLists(1);
        GL11.glNewList(list, 4864);
        GL11.glBegin(7);
        for (Direction dir : Direction.values()) {
            emit(model.getQuads(dir));
        }
        emit(gen);
        GL11.glEnd();
        GL11.glEndList();
        return list;
    }

    private static void emit(List<BakedQuad> l) {
        for (int q = 0; q < l.size(); q++) {
            final int[] v = l.get(q).getVertices();
            final int stride = v.length / 4;
            for (int k = 0; k < 4; k++) {
                final int o = k * stride;
                final int c = v[o + 3];
                GL11.glColor4ub((byte) c, (byte) (c >> 8), (byte) (c >> 16), (byte) (c >>> 24));
                GL11.glTexCoord2f(Float.intBitsToFloat(v[o + 4]), Float.intBitsToFloat(v[o + 5]));
                GL11.glVertex3f(
                        Float.intBitsToFloat(v[o]) - 0.5F,
                        Float.intBitsToFloat(v[o + 1]),
                        Float.intBitsToFloat(v[o + 2]) - 0.5F);
            }
        }
    }
}
