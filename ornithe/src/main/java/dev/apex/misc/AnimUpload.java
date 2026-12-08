package dev.apex.misc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

public final class AnimUpload {
    private AnimUpload() {}

    private static final int UNPACK = 35052, TEX2D = 3553, BGRA = 32993, REV = 33639;
    private static final PersistRing RING = new PersistRing(16L << 20);
    private static ByteBuffer scratch = BufferUtils.createByteBuffer(64 << 10);

    public static boolean upload(
            int[][] data, int w, int h, int x, int y, boolean blur, boolean clamp) {
        try {
            if (data == null
                    || data.length == 0
                    || net.minecraft.client.Minecraft.getInstance().options.anaglyph
                    || !RING.usable()) {
                return false;
            }
            int bytes = 0;
            final int[] at = new int[data.length];
            for (int l = 0; l < data.length; l++) {
                final int lw = w >> l, lh = h >> l;
                if (data[l] == null || data[l].length < lw * lh || lw <= 0 || lh <= 0) {
                    return false;
                }
                at[l] = bytes;
                bytes += (lw * lh * 4 + 15) & ~15;
            }
            if (scratch.capacity() < bytes) {
                scratch = BufferUtils.createByteBuffer(Integer.highestOneBit(bytes - 1) << 1);
            }
            scratch.clear();
            scratch.order(ByteOrder.nativeOrder());
            for (int l = 0; l < data.length; l++) {
                final int lw = w >> l, lh = h >> l;
                scratch.position(at[l]);
                scratch.asIntBuffer().put(data[l], 0, lw * lh);
            }
            scratch.position(0);
            scratch.limit(bytes);
            final long off = RING.put(scratch, bytes, 256);
            scratch.clear();
            if (off < 0L) {
                return false;
            }
            final boolean mip = data.length > 1;
            GL15.glBindBuffer(UNPACK, RING.buffer());
            for (int l = 0; l < data.length; l++) {
                GL11.glTexParameteri(
                        TEX2D, 10241, blur ? (mip ? 9987 : 9729) : (mip ? 9986 : 9728));
                GL11.glTexParameteri(TEX2D, 10240, blur ? 9729 : 9728);
                GL11.glTexParameteri(TEX2D, 10242, clamp ? 10496 : 10497);
                GL11.glTexParameteri(TEX2D, 10243, clamp ? 10496 : 10497);
                GL11.glTexSubImage2D(
                        TEX2D, l, x >> l, y >> l, w >> l, h >> l, BGRA, REV, off + at[l]);
            }
            GL15.glBindBuffer(UNPACK, 0);
            return true;
        } catch (Throwable t) {
            try {
                GL15.glBindBuffer(UNPACK, 0);
            } catch (Throwable ignored) {
            }
            return false;
        }
    }
}
