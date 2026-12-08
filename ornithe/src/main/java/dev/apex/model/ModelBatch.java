package dev.apex.model;

import dev.apex.Apex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.Quad;
import net.minecraft.client.render.model.Vertex;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;

public final class ModelBatch {
    private ModelBatch() {}

    public interface Faces {
        Quad[] of(Box box);
    }

    public interface Sink {
        void draw(float[] data, int vertices);
    }

    public static Faces faces = box -> ((dev.apex.mixin.BoxAccessor) box).apex$faces();
    public static Sink sink;
    static volatile boolean failed;

    public static int hold;

    private static int depth;
    private static final int STRIDE = 8;
    private static float[] data = new float[STRIDE * 4096];
    private static int floats;

    private static final float[][] stack = new float[48][16];
    private static int sp;

    private static final Map<ModelPart, Baked> baked = new WeakHashMap<>();

    static final class Baked {
        float[] v;
        int boxes;
        float scale;
    }

    public static boolean active() {
        return depth > 0;
    }

    public static void begin() {
        if (failed || hold > 0) {
            return;
        }
        if (depth == 0) {
            sp = 0;
            final float[] m = stack[0];
            for (int i = 0; i < 16; i++) {
                m[i] = 0.0F;
            }
            m[0] = m[5] = m[10] = m[15] = 1.0F;
            floats = 0;
        }
        depth++;
    }

    public static void end() {
        if (depth == 0) {
            return;
        }
        if (--depth == 0) {
            flush();
        }
    }

    public static void flushPending() {
        if (depth > 0) {
            flush();
        }
    }

    public static void frameReset() {
        if (depth != 0) {
            depth = 0;
            floats = 0;
            failed = true;
            Apex.LOG.warn("Model batching found an unbalanced scope and switched itself off");
        }
    }

    public static void push() {
        if (sp + 1 >= stack.length) {
            throw new IllegalStateException("matrix stack overflow");
        }
        System.arraycopy(stack[sp], 0, stack[sp + 1], 0, 16);
        sp++;
    }

    public static void pop() {
        if (sp > 0) {
            sp--;
        }
    }

    public static void translate(float x, float y, float z) {
        final float[] m = stack[sp];
        m[12] += m[0] * x + m[4] * y + m[8] * z;
        m[13] += m[1] * x + m[5] * y + m[9] * z;
        m[14] += m[2] * x + m[6] * y + m[10] * z;
        m[15] += m[3] * x + m[7] * y + m[11] * z;
    }

    public static void scale(float x, float y, float z) {
        final float[] m = stack[sp];
        for (int i = 0; i < 4; i++) {
            m[i] *= x;
            m[4 + i] *= y;
            m[8 + i] *= z;
        }
    }

    public static void rotate(float angle, float ax, float ay, float az) {
        double len = Math.sqrt((double) ax * ax + (double) ay * ay + (double) az * az);
        if (len == 0.0) {
            return;
        }
        double x = ax / len, y = ay / len, z = az / len;
        double rad = Math.toRadians(angle);
        double c = Math.cos(rad), s = Math.sin(rad), t = 1.0 - c;
        double r00 = t * x * x + c, r10 = t * x * y + s * z, r20 = t * x * z - s * y;
        double r01 = t * x * y - s * z, r11 = t * y * y + c, r21 = t * y * z + s * x;
        double r02 = t * x * z + s * y, r12 = t * y * z - s * x, r22 = t * z * z + c;
        final float[] m = stack[sp];
        for (int row = 0; row < 4; row++) {
            double a0 = m[row], a1 = m[4 + row], a2 = m[8 + row];
            m[row] = (float) (a0 * r00 + a1 * r10 + a2 * r20);
            m[4 + row] = (float) (a0 * r01 + a1 * r11 + a2 * r21);
            m[8 + row] = (float) (a0 * r02 + a1 * r12 + a2 * r22);
        }
    }

    private static void rotateZYX(float rx, float ry, float rz) {
        final float cx = rx == 0.0F ? 1.0F : (float) Math.cos(rx),
                sx = rx == 0.0F ? 0.0F : (float) Math.sin(rx);
        final float cy = ry == 0.0F ? 1.0F : (float) Math.cos(ry),
                sy = ry == 0.0F ? 0.0F : (float) Math.sin(ry);
        final float cz = rz == 0.0F ? 1.0F : (float) Math.cos(rz),
                sz = rz == 0.0F ? 0.0F : (float) Math.sin(rz);
        final float r00 = cz * cy, r01 = cz * sy * sx - sz * cx, r02 = cz * sy * cx + sz * sx;
        final float r10 = sz * cy, r11 = sz * sy * sx + cz * cx, r12 = sz * sy * cx - cz * sx;
        final float r20 = -sy, r21 = cy * sx, r22 = cy * cx;
        final float[] m = stack[sp];
        for (int row = 0; row < 4; row++) {
            final float a0 = m[row], a1 = m[4 + row], a2 = m[8 + row];
            m[row] = a0 * r00 + a1 * r10 + a2 * r20;
            m[4 + row] = a0 * r01 + a1 * r11 + a2 * r21;
            m[8 + row] = a0 * r02 + a1 * r12 + a2 * r22;
        }
    }

    public static void part(ModelPart p, float f) {
        if (p.invisible || !p.visible) {
            return;
        }
        translate(p.translateX, p.translateY, p.translateZ);
        if (p.rotationX != 0.0F || p.rotationY != 0.0F || p.rotationZ != 0.0F) {
            push();
            translate(p.pivotX * f, p.pivotY * f, p.pivotZ * f);
            rotateZYX(p.rotationX, p.rotationY, p.rotationZ);
            emit(p, f);
            children(p, f);
            pop();
        } else if (p.pivotX == 0.0F && p.pivotY == 0.0F && p.pivotZ == 0.0F) {
            emit(p, f);
            children(p, f);
        } else {
            translate(p.pivotX * f, p.pivotY * f, p.pivotZ * f);
            emit(p, f);
            children(p, f);
            translate(-p.pivotX * f, -p.pivotY * f, -p.pivotZ * f);
        }
        translate(-p.translateX, -p.translateY, -p.translateZ);
    }

    private static void children(ModelPart p, float f) {
        List<ModelPart> c = p.children;
        if (c != null) {
            for (int i = 0; i < c.size(); i++) {
                part(c.get(i), f);
            }
        }
    }

    static Baked bake(ModelPart p, float f) {
        Baked b = baked.get(p);
        if (b != null && b.boxes == p.boxes.size()) {
            return b;
        }
        int quads = 0;
        for (Box box : p.boxes) {
            quads += faces.of(box).length;
        }
        float[] v = new float[quads * 4 * STRIDE];
        int o = 0;
        for (Box box : p.boxes) {
            for (Quad q : faces.of(box)) {
                Vec3d a = q.vertices[1].pos.subtractFrom(q.vertices[0].pos);
                Vec3d c = q.vertices[1].pos.subtractFrom(q.vertices[2].pos);
                Vec3d n = c.cross(a).normalize();
                float nx = (float) n.x, ny = (float) n.y, nz = (float) n.z;
                for (int j = 0; j < 4; j++) {
                    Vertex vx = q.vertices[j];
                    v[o] = (float) (vx.pos.x * f);
                    v[o + 1] = (float) (vx.pos.y * f);
                    v[o + 2] = (float) (vx.pos.z * f);
                    v[o + 3] = vx.u;
                    v[o + 4] = vx.v;
                    v[o + 5] = nx;
                    v[o + 6] = ny;
                    v[o + 7] = nz;
                    o += STRIDE;
                }
            }
        }
        if (b == null) {
            b = new Baked();
            baked.put(p, b);
        }
        b.v = v;
        b.boxes = p.boxes.size();
        b.scale = f;
        return b;
    }

    private static void emit(ModelPart p, float f) {
        if (p.boxes.isEmpty()) {
            return;
        }
        final Baked b = bake(p, f);
        final float[] src = b.v;
        final float[] d = room(src.length);
        final float[] m = stack[sp];
        int w = floats;
        for (int i = 0; i < src.length; i += STRIDE) {
            final float x = src[i], y = src[i + 1], z = src[i + 2];
            d[w] = m[0] * x + m[4] * y + m[8] * z + m[12];
            d[w + 1] = m[1] * x + m[5] * y + m[9] * z + m[13];
            d[w + 2] = m[2] * x + m[6] * y + m[10] * z + m[14];
            d[w + 3] = src[i + 3];
            d[w + 4] = src[i + 4];
            final float nx = src[i + 5], ny = src[i + 6], nz = src[i + 7];
            float tx = m[0] * nx + m[4] * ny + m[8] * nz;
            float ty = m[1] * nx + m[5] * ny + m[9] * nz;
            float tz = m[2] * nx + m[6] * ny + m[10] * nz;
            final float l2 = tx * tx + ty * ty + tz * tz;
            if (l2 > 0.0F && Math.abs(l2 - 1.0F) > 1.0e-6F) {
                final float inv = (float) (1.0 / Math.sqrt(l2));
                tx *= inv;
                ty *= inv;
                tz *= inv;
            }
            d[w + 5] = tx;
            d[w + 6] = ty;
            d[w + 7] = tz;
            w += STRIDE;
        }
        floats = w;
    }

    static float[] top() {
        return stack[sp];
    }

    static float[] room(int need) {
        if (floats + need > data.length) {
            if (floats > 0) {
                draw();
            }
            if (need > data.length) {
                data = new float[need];
            }
        }
        return data;
    }

    static int pos() {
        return floats;
    }

    static void wrote(int end) {
        floats = end;
    }

    private static ByteBuffer dbuf =
            ByteBuffer.allocateDirect(4096 * 32).order(ByteOrder.nativeOrder());
    private static FloatBuffer dfb = dbuf.asFloatBuffer();

    private static void flush() {
        try {
            if (floats > 0) {
                draw();
            }
        } catch (Throwable t) {
            failed = true;
            floats = 0;
            Apex.LOG.warn("Model batching failed and is switched off: {}", t.toString());
        }
    }

    private static void draw() {
        dev.apex.misc.GuiEngine.flush();
        final int vertices = floats / STRIDE;
        final int count = floats;
        floats = 0;
        if (sink != null) {
            sink.draw(data, vertices);
            return;
        }
        if (dev.apex.misc.Legion.on() && dev.apex.misc.Legion.cpuPosed(data, vertices)) {
            return;
        }
        if (dbuf.capacity() < vertices * 32) {
            dbuf = ByteBuffer.allocateDirect(vertices * 32).order(ByteOrder.nativeOrder());
            dfb = dbuf.asFloatBuffer();
        }
        final ByteBuffer b = dbuf;
        dfb.clear();
        dfb.put(data, 0, count);
        b.clear();
        final int first =
                dev.apex.misc.ImmediateVao.begin(dev.apex.misc.ImmediateVao.MODEL, b, vertices, 32);
        if (first >= 0) {
            try {
                GL11.glDrawArrays(GL11.GL_QUADS, first, vertices);
            } finally {
                dev.apex.misc.ImmediateVao.end();
                b.clear();
            }
            return;
        }
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
        final int vbo = dev.apex.misc.StreamVbo.begin(b, vertices * 32);
        try {
            if (vbo >= 0) {
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 32, (long) vbo);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 32, (long) vbo + 12);
                GL11.glNormalPointer(GL11.GL_FLOAT, 32, (long) vbo + 20);
            } else {
                b.position(0);
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 32, b);
                b.position(12);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 32, b);
                b.position(20);
                GL11.glNormalPointer(GL11.GL_FLOAT, 32, b);
            }
            GL11.glDrawArrays(GL11.GL_QUADS, 0, vertices);
        } finally {
            if (vbo >= 0) {
                dev.apex.misc.StreamVbo.end();
            }
            b.clear();
            GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        }
    }
}
