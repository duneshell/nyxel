package dev.apex.font;

public final class TextLookup {
    private TextLookup() {}

    private static final class Pair {
        final String in, out;

        Pair(String in, String out) {
            this.in = in;
            this.out = out;
        }
    }

    private static final class Table {
        final String s;
        final int[] first;

        Table(String s) {
            this.s = s;
            this.first = new int[65536];
            java.util.Arrays.fill(this.first, -1);
            for (int i = s.length() - 1; i >= 0; i--) {
                this.first[s.charAt(i)] = i;
            }
        }
    }

    private static volatile Pair lower = new Pair("", "");
    private static volatile Table[] tables = new Table[0];

    public static String lower(String s) {
        Pair p = lower;
        if (p.in == s) {
            return p.out;
        }
        String o = s.toLowerCase();
        lower = new Pair(s, o);
        return o;
    }

    public static int indexOf(String s, int ch) {
        if (ch < 0 || ch > 0xFFFF || s.length() < 16) {
            return s.indexOf(ch);
        }
        for (Table t : tables) {
            if (t.s == s) {
                return t.first[ch];
            }
        }
        synchronized (TextLookup.class) {
            Table[] cur = tables;
            if (cur.length >= 6) {
                return s.indexOf(ch);
            }
            Table[] next = java.util.Arrays.copyOf(cur, cur.length + 1);
            next[cur.length] = new Table(s);
            tables = next;
            return next[cur.length].first[ch];
        }
    }
}
