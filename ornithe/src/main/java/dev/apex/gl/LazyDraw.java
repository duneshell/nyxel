package dev.apex.gl;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.apex.misc.ImmediateVao;
import dev.apex.misc.MatrixMirror;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.List;
import org.lwjgl.opengl.GL11;

public final class LazyDraw {
    private LazyDraw() {}

    public static int n;
    public static long batches;

    private static final int CAP = 1 << 21, SEGS = 2048;
    private static final ByteBuffer buf =
            ByteBuffer.allocateDirect(CAP).order(ByteOrder.nativeOrder());
    private static final float[] mats = new float[SEGS * 16], now = new float[16];
    private static final int[] segV = new int[SEGS];
    private static final IdentityHashMap<VertexFormat, int[]> INFO = new IdentityHashMap<>();
    private static int used, verts, mode, stride, posOff;
    private static VertexFormat fmt;
    private static boolean busy;

    private static int[] info(VertexFormat f) {
        int[] r = INFO.get(f);
        if (r == null) {
            int pos = -1, uv = 0;
            boolean color = false, ok = true;
            final List<VertexFormatElement> l = f.getElements();
            for (int j = 0; j < l.size(); j++) {
                final VertexFormatElement e = l.get(j);
                switch (e.getUsage()) {
                    case POSITION:
                        if (e.getType().getGlCode() != 5126 || e.getCount() != 3) {
                            ok = false;
                        }
                        pos = f.getOffset(j);
                        break;
                    case UV:
                        if (e.getIndex() > 1) {
                            ok = false;
                        } else {
                            uv |= 1 << e.getIndex();
                        }
                        break;
                    case COLOR:
                        color = true;
                        break;
                }
            }
            r = new int[] {ok && pos >= 0 && color ? 1 : 0, pos, uv};
            INFO.put(f, r);
        }
        return r;
    }

    public static boolean take(BufferBuilder b) {
        if (busy || !LazyState.live() || !ImmediateVao.usable()) {
            return false;
        }
        final int count = b.getVertexCount(), m = b.getDrawMode();
        if (count <= 0 || m != 7 && m != 4 && m != 1) {
            return false;
        }
        final VertexFormat f = b.getFormat();
        final int[] in = info(f);
        final int st = f.getVertexSize(), bytes = count * st;
        if (in[0] == 0
                || (LazyState.programNow() >= 0 ? LazyState.programNow() : LazyState.learnProgram())
                        != 0
                || bytes > CAP / 4
                || MatrixMirror.mode() != 5888
                || LazyState.capState(2896) == 2) {
            return false;
        }
        for (int u = 0; u < 2; u++) {
            if (LazyState.unitCap(u, 3168) == 2
                    || LazyState.unitCap(u, 3169) == 2
                    || LazyState.unitCap(u, 3170) == 2
                    || LazyState.unitCap(u, 3171) == 2
                    || LazyState.unitCap(u, 3553) == 2 && (in[2] >> u & 1) == 0) {
                return false;
            }
        }
        if (!MatrixMirror.peekModelview(now)
                || now[3] != 0.0F
                || now[7] != 0.0F
                || now[11] != 0.0F
                || now[15] != 1.0F) {
            return false;
        }
        if (n != 0 && (f != fmt || m != mode || used + bytes > CAP || n == SEGS)) {
            flush();
        }
        if (n == 0) {
            fmt = f;
            mode = m;
            stride = st;
            posOff = in[1];
        }
        final ByteBuffer src = b.getBuffer();
        final int p = src.position(), l = src.limit();
        src.position(0);
        src.limit(bytes);
        buf.position(used);
        buf.put(src);
        src.limit(l);
        src.position(p);
        System.arraycopy(now, 0, mats, n * 16, 16);
        segV[n++] = count;
        used += bytes;
        verts += count;
        return true;
    }

    public static void flush() {
        if (n == 0 || busy || !LazyState.ownerNow()) {
            return;
        }
        busy = true;
        final int segs = n, total = verts, bytes = used;
        n = 0;
        verts = 0;
        used = 0;
        boolean pushed = false;
        try {
            batches++;
            LazyState.flushPending();
            boolean raw = MatrixMirror.peekModelview(now);
            for (int s = 0; raw && s < segs; s++) {
                for (int i = 0; i < 16; i++) {
                    if (mats[s * 16 + i] != now[i]) {
                        raw = false;
                        break;
                    }
                }
            }
            if (!raw) {
                int vo = 0;
                for (int s = 0; s < segs; s++) {
                    transform(vo * stride + posOff, segV[s], s * 16);
                    vo += segV[s];
                }
                GL11.glPushMatrix();
                pushed = true;
                GL11.glLoadIdentity();
            }
            buf.position(0);
            buf.limit(bytes);
            final int first = ImmediateVao.begin(fmt, buf, total);
            if (first >= 0) {
                try {
                    GL11.glDrawArrays(mode, first, total);
                } finally {
                    ImmediateVao.end();
                }
            } else {
                clientDraw(total);
            }
            GlStateManager.clearColor();
        } finally {
            if (pushed) {
                GL11.glPopMatrix();
            }
            buf.clear();
            busy = false;
        }
    }

    private static void transform(int base, int count, int mo) {
        final float[] m = mats;
        for (int i = 0, o = base; i < count; i++, o += stride) {
            final float x = buf.getFloat(o), y = buf.getFloat(o + 4), z = buf.getFloat(o + 8);
            buf.putFloat(o, m[mo] * x + m[mo + 4] * y + m[mo + 8] * z + m[mo + 12]);
            buf.putFloat(o + 4, m[mo + 1] * x + m[mo + 5] * y + m[mo + 9] * z + m[mo + 13]);
            buf.putFloat(o + 8, m[mo + 2] * x + m[mo + 6] * y + m[mo + 10] * z + m[mo + 14]);
        }
    }

    private static void clientDraw(int total) {
        final List<VertexFormatElement> l = fmt.getElements();
        for (int j = 0; j < l.size(); j++) {
            final VertexFormatElement e = l.get(j);
            final ByteBuffer v = buf.duplicate().order(ByteOrder.nativeOrder());
            v.position(fmt.getOffset(j));
            final int type = e.getType().getGlCode();
            switch (e.getUsage()) {
                case POSITION:
                    GL11.glVertexPointer(e.getCount(), type, stride, v);
                    GL11.glEnableClientState(32884);
                    break;
                case UV:
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0 + e.getIndex());
                    GL11.glTexCoordPointer(e.getCount(), type, stride, v);
                    GL11.glEnableClientState(32888);
                    GLX.clientActiveTexture(GLX.GL_TEXTURE0);
                    break;
                case COLOR:
                    GL11.glColorPointer(e.getCount(), type, stride, v);
                    GL11.glEnableClientState(32886);
                    break;
            }
        }
        try {
            GL11.glDrawArrays(mode, 0, total);
        } finally {
            for (int j = 0; j < l.size(); j++) {
                final VertexFormatElement e = l.get(j);
                switch (e.getUsage()) {
                    case POSITION:
                        GL11.glDisableClientState(32884);
                        break;
                    case UV:
                        GLX.clientActiveTexture(GLX.GL_TEXTURE0 + e.getIndex());
                        GL11.glDisableClientState(32888);
                        GLX.clientActiveTexture(GLX.GL_TEXTURE0);
                        break;
                    case COLOR:
                        GL11.glDisableClientState(32886);
                        break;
                }
            }
        }
    }
}
