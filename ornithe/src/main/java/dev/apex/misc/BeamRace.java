package dev.apex.misc;

import java.lang.invoke.MethodHandle;

final class BeamRace {
    private BeamRace() {}

    static volatile int front;
    private static boolean xTried, xOk;
    private static MethodHandle getImage, xFree, getAttrs, translate, defRoot;
    private static Object dpy, attrs, rx, ry, child;

    private static boolean xInit() {
        if (xTried) {
            return xOk;
        }
        xTried = true;
        try {
            if (!Native.LINUX || System.getenv("DISPLAY") == null || !Native.ok()) {
                return false;
            }
            final String x11 = "libX11.so.6";
            final MethodHandle open =
                    Native.fn(x11, "XOpenDisplay", Native.ADDRESS, Native.ADDRESS);
            getImage =
                    Native.fn(
                            x11,
                            "XGetImage",
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.LONG,
                            Native.INT,
                            Native.INT,
                            Native.INT,
                            Native.INT,
                            Native.LONG,
                            Native.INT);
            xFree = Native.fn(x11, "XFree", Native.INT, Native.ADDRESS);
            getAttrs =
                    Native.fn(
                            x11,
                            "XGetWindowAttributes",
                            Native.INT,
                            Native.ADDRESS,
                            Native.LONG,
                            Native.ADDRESS);
            translate =
                    Native.fn(
                            x11,
                            "XTranslateCoordinates",
                            Native.INT,
                            Native.ADDRESS,
                            Native.LONG,
                            Native.LONG,
                            Native.INT,
                            Native.INT,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS);
            defRoot = Native.fn(x11, "XDefaultRootWindow", Native.LONG, Native.ADDRESS);
            if (open == null
                    || getImage == null
                    || xFree == null
                    || getAttrs == null
                    || translate == null
                    || defRoot == null) {
                return false;
            }
            dpy = open.invokeWithArguments(Native.NULL);
            if (Native.address(dpy) == 0L) {
                return false;
            }
            attrs = Native.alloc(256);
            rx = Native.alloc(4);
            ry = Native.alloc(4);
            child = Native.alloc(8);
            xOk = true;
        } catch (Throwable t) {
            xOk = false;
        }
        return xOk;
    }

    static int pixel(long window, int x, int y) {
        if (window == 0L || !xInit()) {
            return -1;
        }
        try {
            if ((Integer) getAttrs.invokeWithArguments(dpy, window, attrs) == 0) {
                return -1;
            }
            final java.nio.ByteBuffer a =
                    Native.buffer(attrs).order(java.nio.ByteOrder.nativeOrder());
            if (a.getInt(92) != 2) {
                return -1;
            }
            final long root = (Long) defRoot.invokeWithArguments(dpy);
            if ((Integer) getAttrs.invokeWithArguments(dpy, root, attrs) == 0) {
                return -1;
            }
            final int rw = a.getInt(8), rh = a.getInt(12);
            if ((Integer) translate.invokeWithArguments(dpy, window, root, x, y, rx, ry, child)
                    == 0) {
                return -1;
            }
            final int sx = Native.buffer(rx).order(java.nio.ByteOrder.nativeOrder()).getInt(0);
            final int sy = Native.buffer(ry).order(java.nio.ByteOrder.nativeOrder()).getInt(0);
            if (sx < 0 || sy < 0 || sx >= rw || sy >= rh) {
                return -1;
            }
            final Object img = getImage.invokeWithArguments(dpy, window, x, y, 1, 1, -1L, 2);
            final long ia = Native.address(img);
            if (ia == 0L) {
                return -1;
            }
            final java.nio.ByteBuffer ib =
                    Native.at(ia, 48).order(java.nio.ByteOrder.nativeOrder());
            final long data = ib.getLong(16);
            int rgb = -1;
            if (data != 0L) {
                final java.nio.ByteBuffer px = Native.at(data, 4);
                rgb = (px.get(2) & 0xFF) << 16 | (px.get(1) & 0xFF) << 8 | (px.get(0) & 0xFF);
            }
            xFree.invokeWithArguments(img);
            return rgb;
        } catch (Throwable t) {
            return -1;
        }
    }

    static boolean near(int rgb, int r, int g, int b) {
        return rgb >= 0
                && Math.abs((rgb >> 16 & 255) - r) < 48
                && Math.abs((rgb >> 8 & 255) - g) < 48
                && Math.abs((rgb & 255) - b) < 48;
    }
}
