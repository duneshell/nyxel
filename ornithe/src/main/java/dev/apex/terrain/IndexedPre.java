package dev.apex.terrain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

public final class IndexedPre {
    private IndexedPre() {}

    static volatile IntBuffer pre;

    public static void prewarm() {
        final int q = 65536;
        final IntBuffer b =
                ByteBuffer.allocateDirect(q * 6 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        for (int i = 0; i < q; i++) {
            final int v = i * 4;
            b.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3);
        }
        b.flip();
        pre = b;
    }
}
