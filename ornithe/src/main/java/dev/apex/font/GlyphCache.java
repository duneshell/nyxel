package dev.apex.font;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resource.Identifier;

public final class GlyphCache {
    private GlyphCache() {}

    public static final class Run {
        public final float[] data;
        public final Identifier[] tex;
        public final int n;
        public float[] rects;
        public float advance;
        public boolean endBold, endItalic;
        public float endR, endG, endB, endA;
        public int endColor;

        public Run(float[] data, Identifier[] tex, int n) {
            this.data = data;
            this.tex = tex;
            this.n = n;
        }
    }

    public static final class Key {
        final String text;
        final int r, g, b, a, color, flags;
        final int hash;

        public Key(String text, float r, float g, float b, float a, int color, int flags) {
            this.text = text;
            this.r = Float.floatToRawIntBits(r);
            this.g = Float.floatToRawIntBits(g);
            this.b = Float.floatToRawIntBits(b);
            this.a = Float.floatToRawIntBits(a);
            this.color = color;
            this.flags = flags;
            int h = text.hashCode();
            h = h * 31 + this.r;
            h = h * 31 + this.g;
            h = h * 31 + this.b;
            h = h * 31 + this.a;
            h = h * 31 + color;
            h = h * 31 + flags;
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) {
                return false;
            }
            Key k = (Key) o;
            return hash == k.hash
                    && r == k.r
                    && g == k.g
                    && b == k.b
                    && a == k.a
                    && color == k.color
                    && flags == k.flags
                    && text.equals(k.text);
        }
    }

    private static final int MAX = 36864;
    private static final Map<Key, Run> map =
            new LinkedHashMap<Key, Run>(8192, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Key, Run> e) {
                    return size() > MAX;
                }
            };
    private static Object widths, sizes;

    public static void checkFont(Object characterWidths, Object glyphSizes) {
        if (widths != characterWidths || sizes != glyphSizes) {
            widths = characterWidths;
            sizes = glyphSizes;
            map.clear();
        }
    }

    public static Run get(Key k) {
        return map.get(k);
    }

    public static void put(Key k, Run r) {
        map.put(k, r);
    }

    public static boolean lineable(String s) {
        int n = s.length();
        if (n == 0 || n > 200) {
            return false;
        }
        for (int i = 0; i < n - 1; i++) {
            if (s.charAt(i) == '§' && (s.charAt(i + 1) == 'k' || s.charAt(i + 1) == 'K')) {
                return false;
            }
        }
        return true;
    }

    public static boolean hasLines(String s) {
        for (int i = 0, n = s.length() - 1; i < n; i++) {
            if (s.charAt(i) == '§') {
                char c = s.charAt(i + 1);
                if (c == 'm' || c == 'M' || c == 'n' || c == 'N') {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean cacheable(String s) {
        int n = s.length();
        if (n == 0 || n > 200) {
            return false;
        }
        for (int i = 0; i < n - 1; i++) {
            if (s.charAt(i) == '§') {
                switch (s.charAt(i + 1)) {
                    case 'k':
                    case 'K':
                    case 'm':
                    case 'M':
                    case 'n':
                    case 'N':
                        return false;
                    default:
                }
            }
        }
        return true;
    }
}
