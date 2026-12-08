package dev.apex.misc;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class ImmediateVao {
    private ImmediateVao() {}

    private static final int VERTEX_ARRAY_BINDING = 34229;
    public static final int FONT = 1, MODEL = 2;

    private static final class Layout {
        int vao;
        boolean hasColor;
    }

    private static final IdentityHashMap<VertexFormat, Layout> FORMATS = new IdentityHashMap<>();
    private static final Layout[] FIXED = new Layout[3];
    private static int savedVao;
    private static boolean broken;
    private static boolean active;
    public static boolean lastHasColor;

    public static boolean usable() {
        return !broken && !active && !StreamVbo.suspended && StreamVbo.compileDepth == 0;
    }

    public static int begin(VertexFormat format, ByteBuffer src, int vertices) {
        if (dev.apex.gl.LazyDraw.n != 0) {
            dev.apex.gl.LazyDraw.flush();
        }
        if (broken || active || StreamVbo.suspended || StreamVbo.compileDepth > 0) {
            return -1;
        }
        return start(format, 0, src, vertices, format.getVertexSize());
    }

    public static int begin(int fixed, ByteBuffer src, int vertices, int stride) {
        if (dev.apex.gl.LazyDraw.n != 0) {
            dev.apex.gl.LazyDraw.flush();
        }
        if (broken || active || StreamVbo.suspended || StreamVbo.compileDepth > 0) {
            return -1;
        }
        return start(null, fixed, src, vertices, stride);
    }

    private static int start(
            VertexFormat format, int fixed, ByteBuffer src, int vertices, int stride) {
        final int bytes = vertices * stride;
        final int base = StreamVbo.begin(src, bytes, stride);
        if (base < 0) {
            return -1;
        }
        try {
            Layout l = format != null ? FORMATS.get(format) : FIXED[fixed];
            if (l == null) {
                l = create(format, fixed, stride);
                if (format != null) {
                    FORMATS.put(format, l);
                } else {
                    FIXED[fixed] = l;
                }
            }
            savedVao = Bindings.vao();
            GL30.glBindVertexArray(l.vao);
            lastHasColor = l.hasColor;
            active = true;
            return base / stride;
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            active = false;
            StreamVbo.end();
            return -1;
        }
    }

    public static void end() {
        if (!active) {
            return;
        }
        active = false;
        GL30.glBindVertexArray(savedVao);
        StreamVbo.end();
    }

    private static Layout create(VertexFormat format, int fixed, int stride) {
        final Layout l = new Layout();
        final int prevVao = GL11.glGetInteger(VERTEX_ARRAY_BINDING);
        l.vao = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(l.vao);
        try {
            if (format != null) {
                final List<VertexFormatElement> list = format.getElements();
                for (int j = 0; j < list.size(); j++) {
                    final VertexFormatElement e = list.get(j);
                    final int type = e.getType().getGlCode();
                    final long off = format.getOffset(j);
                    switch (e.getUsage()) {
                        case POSITION:
                            GL11.glVertexPointer(e.getCount(), type, stride, off);
                            GL11.glEnableClientState(32884);
                            break;
                        case UV:
                            GLX.clientActiveTexture(GLX.GL_TEXTURE0 + e.getIndex());
                            GL11.glTexCoordPointer(e.getCount(), type, stride, off);
                            GL11.glEnableClientState(32888);
                            GLX.clientActiveTexture(GLX.GL_TEXTURE0);
                            break;
                        case COLOR:
                            GL11.glColorPointer(e.getCount(), type, stride, off);
                            GL11.glEnableClientState(32886);
                            l.hasColor = true;
                            break;
                        case NORMAL:
                            GL11.glNormalPointer(type, stride, off);
                            GL11.glEnableClientState(32885);
                            break;
                        default:
                            break;
                    }
                }
            } else if (fixed == FONT) {
                GL11.glVertexPointer(2, GL11.GL_FLOAT, stride, 0L);
                GL11.glEnableClientState(32884);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, 8L);
                GL11.glEnableClientState(32888);
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, stride, 16L);
                GL11.glEnableClientState(32886);
                l.hasColor = true;
            } else {
                GL11.glVertexPointer(3, GL11.GL_FLOAT, stride, 0L);
                GL11.glEnableClientState(32884);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, 12L);
                GL11.glEnableClientState(32888);
                GL11.glNormalPointer(GL11.GL_FLOAT, stride, 20L);
                GL11.glEnableClientState(32885);
            }
        } finally {
            GL30.glBindVertexArray(prevVao);
        }
        return l;
    }
}
