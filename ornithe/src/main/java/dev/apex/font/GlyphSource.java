package dev.apex.font;

public interface GlyphSource {
    boolean apex$layout(String text, float x, float y, int color, GlyphSink out);
}
