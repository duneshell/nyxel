package dev.apex.misc;

public final class Props {
    private Props() {
    }

    public static long key(int kind, long payload) {
        return 1L << 61 | (long) kind << 56 | payload & 0xFFFFFFFFFFFFFFL;
    }

    private static boolean mine;

    public static boolean replay(long key) {
        mine = false;
        if (StillCache.isOpen()) {
            return false;
        }
        final int kind = (int) (key >> 56 & 15);
        if (StillCache.shape(key, kind == 1 || kind == 2 || kind == 6 || kind == 7)) {
            return true;
        }
        mine = StillCache.isOpen();
        return false;
    }

    public static void done() {
        StillCache.judge();
        if (mine) {
            mine = false;
            StillCache.end();
        }
    }
}
