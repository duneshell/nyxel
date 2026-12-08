package dev.apex.misc;

import java.util.Arrays;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.CactusBlock;
import net.minecraft.block.FireBlock;
import net.minecraft.block.Leaves2Block;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public final class BlockQuiet {
    private BlockQuiet() {}

    private static boolean candidate(Block b) {
        return b instanceof FireBlock
                || b instanceof CactusBlock
                || b instanceof SugarCaneBlock
                || b instanceof LeavesBlock
                || b instanceof Leaves2Block;
    }

    private static boolean dead;
    public static long skipped;

    public static boolean narrow;

    private static final ClassValue<Boolean> INERT =
            new ClassValue<>() {
                @Override
                protected Boolean computeValue(Class<?> c) {
                    return c.getName().startsWith("net.minecraft.")
                            && (net.minecraft.block.PlantBlock.class.isAssignableFrom(c)
                                    || net.minecraft.block.SugarCaneBlock.class.isAssignableFrom(c)
                                    || c == net.minecraft.block.Blocks.AIR.getClass());
                }
            };

    private static boolean inert(Block b) {
        return INERT.get(b.getClass())
                && !b.isOpaqueCube()
                && !b.isFullCube()
                && b.getLightLevel() == 0
                && b.getOpacity() == 0;
    }

    public static boolean local(BlockState a, BlockState b) {
        if (a == null || b == null) {
            return false;
        }
        final Block x = a.getBlock(), y = b.getBlock();
        return inert(x)
                && inert(y)
                && x.isTranslucent() == y.isTranslucent()
                && x.getAmbientOcclusionLight() == y.getAmbientOcclusionLight();
    }

    public static boolean invisible(BlockState a, BlockState b, World world, BlockPos pos) {
        if (dead || a == null || b == null) {
            return false;
        }
        if (a == b) {
            return true;
        }
        final Block block = a.getBlock();
        if (block != b.getBlock() || !candidate(block)) {
            return false;
        }
        try {
            final var d = Minecraft.getInstance().getBlockRenderDispatcher();
            final boolean same = same(d.getModel(a, world, pos), d.getModel(b, world, pos));
            if (same && skipped++ == 0) {}
            return same;
        } catch (Throwable t) {
            dead = true;
            dev.apex.Apex.LOG.warn("Quiet block updates switched off: {}", t.toString());
            return false;
        }
    }

    private static boolean same(BakedModel x, BakedModel y) {
        if (x == y) {
            return true;
        }
        if (x == null || y == null || x.useAmbientOcclusion() != y.useAmbientOcclusion()) {
            return false;
        }
        for (Direction dir : Direction.values()) {
            if (!same(x.getQuads(dir), y.getQuads(dir))) {
                return false;
            }
        }
        return same(x.getQuads(), y.getQuads());
    }

    private static boolean same(List<BakedQuad> p, List<BakedQuad> q) {
        final int n = p.size();
        if (n != q.size()) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            final BakedQuad a = p.get(i), b = q.get(i);
            if (a != b
                    && (a.getTintIndex() != b.getTintIndex()
                            || a.getFace() != b.getFace()
                            || !Arrays.equals(a.getVertices(), b.getVertices()))) {
                return false;
            }
        }
        return true;
    }
}
