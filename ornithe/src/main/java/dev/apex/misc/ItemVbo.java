package dev.apex.misc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.resource.model.BakedQuad;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;

public final class ItemVbo {
    private ItemVbo() {}

    private static final int ARRAY = 34962;
    private static final int STATIC = 35044;
    private static final int SIZE = 8 << 20;
    private static final int STRIDE = 28;

    private static int id;
    private static int used;
    private static boolean broken;
    private static final ByteBuffer scratch =
            ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());

    public static void reset() {
        used = 0;
    }

    public static int build(BakedModel model, int color, int[] countOut) {
        if (broken) {
            return -1;
        }
        try {
            final int abgr =
                    color == -1
                            ? -1
                            : (color >>> 24) << 24
                                    | (color & 255) << 16
                                    | (color >> 8 & 255) << 8
                                    | (color >> 16 & 255);
            final ByteBuffer b = scratch;
            b.clear();
            int verts = 0;
            for (int d = 0; d <= 6; d++) {
                final List<BakedQuad> l =
                        d < 6 ? model.getQuads(Direction.values()[d]) : model.getQuads();
                for (int q = 0, n = l.size(); q < n; q++) {
                    final BakedQuad bq = l.get(q);
                    final int[] v = bq.getVertices();
                    final Vec3i nv = bq.getFace().getNormal();
                    final int nrm =
                            (byte) (nv.getX() * 127.0F) & 255
                                    | ((byte) (nv.getY() * 127.0F) & 255) << 8
                                    | ((byte) (nv.getZ() * 127.0F) & 255) << 16;
                    final int stride = v.length / 4;
                    if (b.remaining() < 4 * STRIDE) {
                        return -1;
                    }
                    for (int k = 0; k < 4; k++) {
                        final int o = k * stride;
                        b.putInt(v[o])
                                .putInt(v[o + 1])
                                .putInt(v[o + 2])
                                .putInt(abgr)
                                .putInt(v[o + 4])
                                .putInt(v[o + 5])
                                .putInt(nrm);
                        verts++;
                    }
                }
            }
            final int bytes = verts * STRIDE;
            if (verts == 0 || used + bytes > SIZE) {
                return -1;
            }
            final int prev = Bindings.arrayBuffer();
            if (id == 0) {
                id = GL15.glGenBuffers();
                GL15.glBindBuffer(ARRAY, id);
                GL15.glBufferData(ARRAY, (long) SIZE, STATIC);
            } else {
                GL15.glBindBuffer(ARRAY, id);
            }
            b.position(0);
            b.limit(bytes);
            GL15.glBufferSubData(ARRAY, (long) used, b);
            GL15.glBindBuffer(ARRAY, prev);
            final int first = used / STRIDE;
            used += bytes;
            countOut[0] = verts;
            return first;
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            return -1;
        }
    }

    public static void draw(int first, int count) {
        final int prev = Bindings.arrayBuffer();
        GL15.glBindBuffer(ARRAY, id);
        GL13.glClientActiveTexture(33984);
        GL11.glVertexPointer(3, 5126, STRIDE, 0L);
        GL11.glColorPointer(4, 5121, STRIDE, 12L);
        GL11.glTexCoordPointer(2, 5126, STRIDE, 16L);
        GL11.glNormalPointer(5120, STRIDE, 24L);
        GL11.glEnableClientState(32884);
        GL11.glEnableClientState(32886);
        GL11.glEnableClientState(32888);
        GL11.glEnableClientState(32885);
        GL11.glDrawArrays(GL11.GL_QUADS, first, count);
        GL11.glDisableClientState(32885);
        GL11.glDisableClientState(32888);
        GL11.glDisableClientState(32886);
        GL11.glDisableClientState(32884);
        GL15.glBindBuffer(ARRAY, prev);
    }
}
