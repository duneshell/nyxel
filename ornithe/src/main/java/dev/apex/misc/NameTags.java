package dev.apex.misc;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.render.TextRenderer;

public final class NameTags {
    private NameTags() {}

    private static final Map<String, Integer> widths =
            new LinkedHashMap<String, Integer>(256, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> e) {
                    return size() > 3072;
                }
            };
    private static Object font;

    public static int width(TextRenderer f, String s) {
        if (font != f) {
            font = f;
            widths.clear();
            LabelBatch.resetMeshes();
            StillCache.reset();
            Decor.reset();
        }
        Integer w = widths.get(s);
        if (w == null) {
            w = f.getWidth(s);
            widths.put(s, w);
        }
        return w;
    }

    public static void reset() {
        widths.clear();
        LabelBatch.resetMeshes();
        StillCache.reset();
    }
}
