package dev.apex.misc;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

final class ArrayDraw {
    private ArrayDraw() {}

    private static boolean armed;

    static void on(int base, int bytes) {
        GL13.glClientActiveTexture(33984);
        GL11.glVertexPointer(3, 5126, bytes, (long) base);
        GL11.glTexCoordPointer(2, 5126, bytes, (long) base + 12);
        GL11.glNormalPointer(5126, bytes, (long) base + 20);
        GL11.glEnableClientState(32884);
        GL11.glEnableClientState(32888);
        GL11.glEnableClientState(32885);
        GL13.glClientActiveTexture(33985);
        GL11.glTexCoordPointer(2, 5126, bytes, (long) base + 32);
        GL11.glEnableClientState(32888);
        armed = true;
    }

    static void off() {
        if (!armed) {
            return;
        }
        armed = false;
        GL11.glDisableClientState(32888);
        GL13.glClientActiveTexture(33984);
        GL11.glDisableClientState(32885);
        GL11.glDisableClientState(32888);
        GL11.glDisableClientState(32884);
        StreamVbo.end();
    }
}
