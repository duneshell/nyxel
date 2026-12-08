package dev.apex.misc;

import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;

final class RawMouse {
    private RawMouse() {}

    private static volatile boolean ok, started;
    private static volatile double totalX, totalY;

    static boolean ok() {
        return ok;
    }

    private static final int KEYS = 256;
    private static final int[] keyBuf = new int[KEYS];
    private static final long[] keyTime = new long[KEYS];
    private static final boolean[] down = new boolean[256];
    private static final long[] releasedAt = new long[256];
    private static volatile long consumed;
    static volatile long gameWindow;
    private static volatile long keySeq;
    private static volatile boolean keysOk;

    static boolean keysOk() {
        return keysOk;
    }

    static long keySeq() {
        return keySeq;
    }

    static long keyTime(long seq) {
        return seq <= 0 || seq <= keySeq - KEYS ? 0L : keyTime[(int) (seq % KEYS)];
    }

    static long consumed() {
        return consumed;
    }

    static boolean isDown(int x11Keycode) {
        return x11Keycode > 0 && x11Keycode < 256 && down[x11Keycode];
    }

    static long releasedAt(int x11Keycode) {
        return x11Keycode > 0 && x11Keycode < 256 ? releasedAt[x11Keycode] : 0L;
    }

    static void consume(int c) {
        if (c == 0) {
            return;
        }
        final long top = keySeq;
        for (long q = consumed + 1; q <= top && q <= consumed + 16; q++) {
            if (key(q) == c) {
                consumed = q;
                return;
            }
        }
    }

    static int key(long seq) {
        return seq <= 0 || seq <= keySeq - KEYS ? 0 : keyBuf[(int) (seq % KEYS)];
    }

    private static final String CYR_LOWER = "юабцдефгхийклмнопярстужвьызшэщчъ";
    private static final String CYR_UPPER = "ЮАБЦДЕФГХИЙКЛМНОПЯРСТУЖВЬЫЗШЭЩЧЪ";

    static int keysymChar(long ks) {
        if (ks == 0xff08L) {
            return -1;
        }
        if (ks == 0xff0dL || ks == 0xff8dL || ks == 0xff1bL) {
            return -2;
        }
        if (ks >= 0x20L && ks <= 0x7eL || ks >= 0xa0L && ks <= 0xffL) {
            return (int) ks;
        }
        if ((ks & 0xff000000L) == 0x01000000L) {
            return (int) (ks & 0x00ffffffL);
        }
        if (ks >= 0x6c0L && ks <= 0x6dfL) {
            return CYR_LOWER.charAt((int) (ks - 0x6c0L));
        }
        if (ks >= 0x6e0L && ks <= 0x6ffL) {
            return CYR_UPPER.charAt((int) (ks - 0x6e0L));
        }
        return switch ((int) ks) {
            case 0x6a3 -> 'ё';
            case 0x6b3 -> 'Ё';
            case 0x6a4 -> 'є';
            case 0x6b4 -> 'Є';
            case 0x6a6 -> 'і';
            case 0x6b6 -> 'І';
            case 0x6a7 -> 'ї';
            case 0x6b7 -> 'Ї';
            case 0x6ad -> 'ґ';
            case 0x6bd -> 'Ґ';
            case 0xff80 -> ' ';
            default -> ks >= 0xffb0L && ks <= 0xffb9L ? '0' + (int) (ks - 0xffb0L) : 0;
        };
    }

    private static void pushKey(int c) {
        final long n = keySeq + 1;
        keyBuf[(int) (n % KEYS)] = c;
        keyTime[(int) (n % KEYS)] = System.nanoTime();
        keySeq = n;
    }

    static double x() {
        return totalX;
    }

    static double y() {
        return totalY;
    }

    static final class Pointer {
        private static MethodHandle query;
        private static Object dpy, rootR, childR, rx, ry, wx, wy, mask;
        private static long win;
        private static boolean tried, ok;

        static boolean query(long window, int[] out) {
            try {
                if (!tried) {
                    tried = true;
                    if (!Native.LINUX || System.getenv("DISPLAY") == null || window == 0L) {
                        return false;
                    }
                    final MethodHandle open =
                            Native.fn(
                                    "libX11.so.6", "XOpenDisplay", Native.ADDRESS, Native.ADDRESS);
                    query =
                            Native.fn(
                                    "libX11.so.6",
                                    "XQueryPointer",
                                    Native.INT,
                                    Native.ADDRESS,
                                    Native.LONG,
                                    Native.ADDRESS,
                                    Native.ADDRESS,
                                    Native.ADDRESS,
                                    Native.ADDRESS,
                                    Native.ADDRESS,
                                    Native.ADDRESS,
                                    Native.ADDRESS);
                    if (open == null || query == null) {
                        return false;
                    }
                    dpy = open.invokeWithArguments(Native.NULL);
                    if (Native.address(dpy) == 0L) {
                        return false;
                    }
                    rootR = Native.alloc(8);
                    childR = Native.alloc(8);
                    rx = Native.alloc(4);
                    ry = Native.alloc(4);
                    wx = Native.alloc(4);
                    wy = Native.alloc(4);
                    mask = Native.alloc(4);
                    win = window;
                    ok = true;
                }
                if (!ok) {
                    return false;
                }
                final int r =
                        (Integer)
                                query.invokeWithArguments(
                                        dpy, win, rootR, childR, rx, ry, wx, wy, mask);
                if (r == 0) {
                    return false;
                }
                out[0] = Native.buffer(wx).getInt(0);
                out[1] = Native.buffer(wy).getInt(0);
                return true;
            } catch (Throwable t) {
                ok = false;
                return false;
            }
        }
    }

    static void start() {
        if (started || !Native.LINUX || System.getenv("DISPLAY") == null) {
            return;
        }
        started = true;
        final Thread t = new Thread(RawMouse::run, "Nyxel-RawMouse");
        t.setDaemon(true);
        t.start();
    }

    private static void run() {
        try {
            final String x11 = "libX11.so.6", xi = "libXi.so.6";
            final MethodHandle open =
                    Native.fn(x11, "XOpenDisplay", Native.ADDRESS, Native.ADDRESS);
            final MethodHandle root =
                    Native.fn(x11, "XDefaultRootWindow", Native.LONG, Native.ADDRESS);
            final MethodHandle query =
                    Native.fn(
                            x11,
                            "XQueryExtension",
                            Native.INT,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS);
            final MethodHandle next =
                    Native.fn(x11, "XNextEvent", Native.INT, Native.ADDRESS, Native.ADDRESS);
            final MethodHandle getData =
                    Native.fn(x11, "XGetEventData", Native.INT, Native.ADDRESS, Native.ADDRESS);
            final MethodHandle freeData =
                    Native.fn(x11, "XFreeEventData", null, Native.ADDRESS, Native.ADDRESS);
            final MethodHandle flush = Native.fn(x11, "XFlush", Native.INT, Native.ADDRESS);
            final MethodHandle version =
                    Native.fn(
                            xi,
                            "XIQueryVersion",
                            Native.INT,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS);
            final MethodHandle select =
                    Native.fn(
                            xi,
                            "XISelectEvents",
                            Native.INT,
                            Native.ADDRESS,
                            Native.LONG,
                            Native.ADDRESS,
                            Native.INT);
            if (open == null
                    || root == null
                    || query == null
                    || next == null
                    || getData == null
                    || freeData == null
                    || version == null
                    || select == null) {
                return;
            }
            final Object dpy = open.invokeWithArguments(Native.NULL);
            if (Native.address(dpy) == 0L) {
                return;
            }
            final Object pOp = Native.alloc(4), pEv = Native.alloc(4), pErr = Native.alloc(4);
            if ((Integer)
                            query.invokeWithArguments(
                                    dpy, Native.cString("XInputExtension"), pOp, pEv, pErr)
                    == 0) {
                return;
            }
            final int opcode = Native.buffer(pOp).getInt(0);
            final Object maj = Native.alloc(4), min = Native.alloc(4);
            Native.buffer(maj).putInt(0, 2);
            Native.buffer(min).putInt(0, 2);
            if ((Integer) version.invokeWithArguments(dpy, maj, min) != 0) {
                return;
            }
            final Object maskBytes = Native.alloc(4);
            final ByteBuffer mb = Native.buffer(maskBytes);
            mb.put(0, (byte) 0).put(1, (byte) 0x60).put(2, (byte) 0x02).put(3, (byte) 0);
            final Object mask = Native.alloc(16);
            final ByteBuffer m = Native.buffer(mask);
            m.putInt(0, 1);
            m.putInt(4, 4);
            m.putLong(8, Native.address(maskBytes));
            final long rootWin = (Long) root.invokeWithArguments(dpy);
            select.invokeWithArguments(dpy, rootWin, mask, 1);
            if (flush != null) {
                flush.invokeWithArguments(dpy);
            }
            ok = true;
            final MethodHandle kcToKs =
                    Native.fn(
                            x11,
                            "XkbKeycodeToKeysym",
                            Native.LONG,
                            Native.ADDRESS,
                            Native.INT,
                            Native.INT,
                            Native.INT);
            final MethodHandle getState =
                    Native.fn(
                            x11,
                            "XkbGetState",
                            Native.INT,
                            Native.ADDRESS,
                            Native.INT,
                            Native.ADDRESS);
            final Object state = Native.alloc(32);
            final MethodHandle getFocus =
                    Native.fn(
                            x11,
                            "XGetInputFocus",
                            Native.INT,
                            Native.ADDRESS,
                            Native.ADDRESS,
                            Native.ADDRESS);
            final Object focusW = Native.alloc(8), focusR = Native.alloc(4);
            keysOk = kcToKs != null && getState != null;
            final Object ev = Native.alloc(192);
            final ByteBuffer eb = Native.buffer(ev);
            while (true) {
                next.invokeWithArguments(dpy, ev);
                final int evtype = eb.getInt(36);
                if (eb.getInt(0) != 35
                        || eb.getInt(32) != opcode
                        || (evtype != 17 && evtype != 13 && evtype != 14)) {
                    continue;
                }
                if (evtype == 13 || evtype == 14) {
                    if (!keysOk || (Integer) getData.invokeWithArguments(dpy, ev) == 0) {
                        continue;
                    }
                    try {
                        final ByteBuffer raw = Native.at(eb.getLong(48), 96);
                        if (raw == null) {
                            continue;
                        }
                        final int keycode = raw.getInt(56);
                        final long gw = gameWindow;
                        if (gw != 0L && getFocus != null) {
                            getFocus.invokeWithArguments(dpy, focusW, focusR);
                            if (Native.buffer(focusW).getLong(0) != gw) {
                                if (keycode > 0 && keycode < 256) {
                                    down[keycode] = false;
                                }
                                continue;
                            }
                        }
                        if (evtype == 14) {
                            if (keycode > 0 && keycode < 256) {
                                down[keycode] = false;
                                releasedAt[keycode] = System.nanoTime();
                            }
                            continue;
                        }
                        if (keycode > 0 && keycode < 256) {
                            down[keycode] = true;
                        }
                        getState.invokeWithArguments(dpy, 0x0100, state);
                        final ByteBuffer st = Native.buffer(state);
                        final int group = st.get(0) & 0xFF, mods = st.get(6) & 0xFF;
                        if ((mods & 4) != 0) {
                            continue;
                        }
                        final long ks =
                                (Long)
                                        kcToKs.invokeWithArguments(
                                                dpy, keycode, group, (mods & 1) != 0 ? 1 : 0);
                        int c = keysymChar(ks);
                        if (c > 0 && (mods & 2) != 0 && Character.isLetter(c)) {
                            c =
                                    Character.isUpperCase(c)
                                            ? Character.toLowerCase(c)
                                            : Character.toUpperCase(c);
                        }
                        if (c != 0) {
                            pushKey(c);
                        }
                    } finally {
                        freeData.invokeWithArguments(dpy, ev);
                    }
                    continue;
                }
                if ((Integer) getData.invokeWithArguments(dpy, ev) == 0) {
                    continue;
                }
                try {
                    final long data = eb.getLong(48);
                    final ByteBuffer raw = Native.at(data, 96);
                    if (raw == null) {
                        continue;
                    }
                    final int maskLen = raw.getInt(64);
                    final long maskPtr = raw.getLong(72), valPtr = raw.getLong(88);
                    if (maskLen <= 0 || maskPtr == 0L || valPtr == 0L) {
                        continue;
                    }
                    final ByteBuffer vm = Native.at(maskPtr, maskLen);
                    final ByteBuffer vals = Native.at(valPtr, 8L * maskLen * 8);
                    int idx = 0;
                    double dx = 0.0, dy = 0.0;
                    for (int axis = 0; axis < Math.min(maskLen * 8, 8); axis++) {
                        if ((vm.get(axis >> 3) & (1 << (axis & 7))) != 0) {
                            final double v = vals.getDouble(idx * 8);
                            if (axis == 0) {
                                dx = v;
                            } else if (axis == 1) {
                                dy = v;
                            }
                            idx++;
                        }
                    }
                    totalX += dx;
                    totalY += dy;
                } finally {
                    freeData.invokeWithArguments(dpy, ev);
                }
            }
        } catch (Throwable t) {
            ok = false;
        }
    }
}
