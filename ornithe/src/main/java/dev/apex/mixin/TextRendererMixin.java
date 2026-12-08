package dev.apex.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.font.FontBatch;
import dev.apex.font.GlyphCache;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TextRenderer.class)
public abstract class TextRendererMixin implements dev.apex.font.GlyphSource {
    @Shadow protected float x;
    @Shadow protected float y;
    @Shadow protected float r;
    @Shadow protected float g;
    @Shadow protected float b;
    @Shadow protected float a;
    @Shadow protected int color;
    @Shadow protected boolean obfuscated;
    @Shadow protected boolean bold;
    @Shadow protected boolean italic;
    @Shadow protected boolean underlined;
    @Shadow protected boolean strikethrough;
    @Shadow protected boolean unicode;

    @org.spongepowered.asm.mixin.Unique private GlyphCache.Key apex$key;
    @org.spongepowered.asm.mixin.Unique private float apex$startX;
    @Shadow protected int[] characterWidths;
    @Shadow protected byte[] glyphSizes;
    @Shadow @Final private TextureManager textureManager;
    @Shadow @Final private Identifier fontLocation;

    @Shadow
    protected abstract Identifier getFontPage(int page);

    @Shadow private int[] colors;
    @Shadow public int fontHeight;

    @Shadow
    protected abstract float drawGlyph(char c, boolean italic);

    @Inject(method = "draw(Ljava/lang/String;FFIZ)I", at = @At("HEAD"))
    private void apex$enter(
            String text,
            float x,
            float y,
            int color,
            boolean shadow,
            CallbackInfoReturnable<Integer> cir) {
        FontBatch.enter();
    }

    @Inject(method = "draw(Ljava/lang/String;FFIZ)I", at = @At("RETURN"))
    private void apex$leave(
            String text,
            float x,
            float y,
            int color,
            boolean shadow,
            CallbackInfoReturnable<Integer> cir) {
        FontBatch.leave();
    }

    @Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void apex$begin(String text, boolean shadow, CallbackInfo ci) {
        if (FontBatch.usable() && !FontBatch.inOuter()) {
            FontBatch.begin();
        }
        FontBatch.rec = false;
        this.apex$key = null;
        if (FontBatch.active
                && text != null
                && !this.obfuscated
                && (this.underlined || this.strikethrough || GlyphCache.hasLines(text))
                && GlyphCache.lineable(text)) {
            this.apex$layerLines(text, shadow);
            if (!FontBatch.inOuter()) {
                FontBatch.end();
            }
            ci.cancel();
            return;
        }
        if ((!FontBatch.active)
                || text == null
                || this.obfuscated
                || this.underlined
                || this.strikethrough
                || !GlyphCache.cacheable(text)) {
            return;
        }
        GlyphCache.checkFont(this.characterWidths, this.glyphSizes);
        int flags =
                (shadow ? 1 : 0)
                        | (this.bold ? 2 : 0)
                        | (this.italic ? 4 : 0)
                        | (this.unicode ? 8 : 0);
        GlyphCache.Key key =
                new GlyphCache.Key(text, this.r, this.g, this.b, this.a, this.color, flags);
        GlyphCache.Run run = GlyphCache.get(key);
        if (run == null) {
            this.apex$key = key;
            this.apex$startX = this.x;
            FontBatch.recStart(this.x, this.y);
            return;
        }
        final float sr = FontBatch.r, sg = FontBatch.g, sb = FontBatch.b, sa = FontBatch.a;
        final float ox = this.x, oy = this.y;
        final float[] d = run.data;
        for (int i = 0, o = 0; i < run.n; i++, o += 12) {
            FontBatch.r = d[o + 8];
            FontBatch.g = d[o + 9];
            FontBatch.b = d[o + 10];
            FontBatch.a = d[o + 11];
            FontBatch.add(
                    this.textureManager,
                    run.tex[i],
                    ox + d[o],
                    oy + d[o + 1],
                    d[o + 2],
                    d[o + 3],
                    d[o + 4],
                    d[o + 5],
                    d[o + 6],
                    d[o + 7]);
        }
        FontBatch.r = sr;
        FontBatch.g = sg;
        FontBatch.b = sb;
        FontBatch.a = sa;
        this.x = ox + run.advance;
        this.bold = run.endBold;
        this.italic = run.endItalic;
        this.color = run.endColor;
        this.r = run.endR;
        this.g = run.endG;
        this.b = run.endB;
        this.a = run.endA;
        if (run.endR != sr || run.endG != sg || run.endB != sb || run.endA != sa) {
            GlStateManager.color4f(run.endR, run.endG, run.endB, run.endA);
        }
        ci.cancel();
    }

    @Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("RETURN"))
    private void apex$end(String text, boolean shadow, CallbackInfo ci) {
        if (this.apex$key != null) {
            GlyphCache.Key key = this.apex$key;
            this.apex$key = null;
            GlyphCache.Run run = FontBatch.recStop();
            if (run != null) {
                run.advance = this.x - this.apex$startX;
                run.endBold = this.bold;
                run.endItalic = this.italic;
                run.endColor = this.color;
                run.endR = this.r;
                run.endG = this.g;
                run.endB = this.b;
                run.endA = this.a;
                GlyphCache.put(key, run);
            }
        }
        if (!FontBatch.inOuter()) {
            FontBatch.end();
        }
    }

    @Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("HEAD"), require = 0)
    private void apex$layerBegin(String text, boolean shadow, CallbackInfo ci) {
        FontBatch.layer = shadow ? 0 : 1;
    }

    @Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("RETURN"), require = 0)
    private void apex$layerEnd(String text, boolean shadow, CallbackInfo ci) {
        FontBatch.layer = 1;
    }

    @Inject(
            method = "drawLayer(Ljava/lang/String;Z)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/platform/GlStateManager;disableTexture()V"))
    private void apex$beforeLines(String text, boolean shadow, CallbackInfo ci) {
        FontBatch.flushPending();
    }

    @Redirect(
            method = "drawLayer(Ljava/lang/String;Z)V",
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/lang/String;toLowerCase(Ljava/util/Locale;)Ljava/lang/String;"))
    private String apex$lower(String s, java.util.Locale locale) {
        return dev.apex.font.TextLookup.lower(s);
    }

    @Redirect(
            method = {
                "drawLayer(Ljava/lang/String;Z)V",
                "getWidth(Ljava/lang/String;)I",
                "getWidth(C)I",
                "drawGlyph(CZ)F"
            },
            require = 0,
            at = @At(value = "INVOKE", target = "Ljava/lang/String;indexOf(I)I"))
    private int apex$indexOf(String s, int ch) {
        return dev.apex.font.TextLookup.indexOf(s, ch);
    }

    @Inject(method = "drawBasicGlyph", at = @At("HEAD"), cancellable = true)
    private void apex$ascii(int ch, boolean italic, CallbackInfoReturnable<Float> cir) {
        if (!FontBatch.active) {
            return;
        }
        int u = ch % 16 * 8;
        int v = ch / 16 * 8;
        float skew = italic ? 1.0F : 0.0F;
        float f = 7.99F;
        FontBatch.add(
                this.textureManager,
                this.fontLocation,
                this.x,
                this.y,
                skew,
                f - 1.0F,
                u / 128.0F,
                v / 128.0F,
                (u + f - 1.0F) / 128.0F,
                (v + 7.99F) / 128.0F);
        cir.setReturnValue((float) this.characterWidths[ch]);
    }

    @Inject(method = "drawUnicodeGlyph", at = @At("HEAD"), cancellable = true)
    private void apex$unicode(char c, boolean italic, CallbackInfoReturnable<Float> cir) {
        if (!FontBatch.active) {
            return;
        }
        if (this.glyphSizes[c] == 0) {
            cir.setReturnValue(0.0F);
            return;
        }
        int page = c / 256;
        int packed = this.glyphSizes[c] & 0xFF;
        int j = packed >>> 4;
        int k = packed & 15;
        float left = j;
        float right = k + 1;
        float u = (c % 16 * 16) + left;
        float v = ((c & 255) / 16 * 16);
        float w = right - left - 0.02F;
        float skew = italic ? 1.0F : 0.0F;
        FontBatch.add(
                this.textureManager,
                this.getFontPage(page),
                this.x,
                this.y,
                skew,
                w / 2.0F,
                u / 256.0F,
                v / 256.0F,
                (u + w) / 256.0F,
                (v + 15.98F) / 256.0F);
        cir.setReturnValue((right - left) / 2.0F + 1.0F);
    }

    @org.spongepowered.asm.mixin.Unique private final String[] apex$wKey = new String[4096];
    @org.spongepowered.asm.mixin.Unique private final boolean[] apex$wUni = new boolean[4096];
    @org.spongepowered.asm.mixin.Unique private final int[] apex$wVal = new int[4096];

    @Inject(method = "getWidth(Ljava/lang/String;)I", at = @At("HEAD"), cancellable = true)
    private void apex$widthGet(String text, CallbackInfoReturnable<Integer> cir) {
        if ((text == null) || text.length() < 3) {
            return;
        }
        int slot = (System.identityHashCode(text) * 31 + (this.unicode ? 1 : 0)) & 4095;
        if (this.apex$wKey[slot] == text && this.apex$wUni[slot] == this.unicode) {
            cir.setReturnValue(this.apex$wVal[slot]);
        }
    }

    @Inject(method = "getWidth(Ljava/lang/String;)I", at = @At("RETURN"))
    private void apex$widthPut(String text, CallbackInfoReturnable<Integer> cir) {
        if ((text == null) || text.length() < 3) {
            return;
        }
        int slot = (System.identityHashCode(text) * 31 + (this.unicode ? 1 : 0)) & 4095;
        this.apex$wKey[slot] = text;
        this.apex$wUni[slot] = this.unicode;
        this.apex$wVal[slot] = cir.getReturnValue();
    }

    @Inject(method = "reload", at = @At("HEAD"))
    private void apex$reload(
            net.minecraft.client.resource.manager.ResourceManager rm, CallbackInfo ci) {
        java.util.Arrays.fill(this.apex$wKey, null);
        FontBatch.generation++;
        GlyphCache.checkFont(null, null);
    }

    @org.spongepowered.asm.mixin.Unique
    private void apex$layerLines(String string, boolean bl) {
        final String low = string.toLowerCase(java.util.Locale.ENGLISH);
        final int len = string.length();
        for (int i = 0; i < len; i++) {
            final char c = string.charAt(i);
            if (c == 167 && i + 1 < len) {
                final char cc = i + 1 < low.length() ? low.charAt(i + 1) : string.charAt(i + 1);
                int j = dev.apex.font.TextLookup.indexOf(dev.apex.font.LayerChars.CODES, cc);
                if (j < 16) {
                    this.obfuscated = false;
                    this.bold = false;
                    this.strikethrough = false;
                    this.underlined = false;
                    this.italic = false;
                    if (j < 0 || j > 15) {
                        j = 15;
                    }
                    if (bl) {
                        j += 16;
                    }
                    final int k = this.colors[j];
                    this.color = k;
                    GlStateManager.color4f(
                            (k >> 16) / 255.0F,
                            (k >> 8 & 0xFF) / 255.0F,
                            (k & 0xFF) / 255.0F,
                            this.a);
                } else if (j == 16) {
                    this.obfuscated = true;
                } else if (j == 17) {
                    this.bold = true;
                } else if (j == 18) {
                    this.strikethrough = true;
                } else if (j == 19) {
                    this.underlined = true;
                } else if (j == 20) {
                    this.italic = true;
                } else if (j == 21) {
                    this.obfuscated = false;
                    this.bold = false;
                    this.strikethrough = false;
                    this.underlined = false;
                    this.italic = false;
                    GlStateManager.color4f(this.r, this.g, this.b, this.a);
                }
                i++;
            } else {
                final int j = dev.apex.font.TextLookup.indexOf(dev.apex.font.LayerChars.CHARS, c);
                final float f = this.unicode ? 0.5F : 1.0F;
                final boolean bl2 = (c == 0 || j == -1 || this.unicode) && bl;
                if (bl2) {
                    this.x -= f;
                    this.y -= f;
                }
                float g = this.drawGlyph(c, this.italic);
                if (bl2) {
                    this.x += f;
                    this.y += f;
                }
                if (this.bold) {
                    this.x += f;
                    if (bl2) {
                        this.x -= f;
                        this.y -= f;
                    }
                    this.drawGlyph(c, this.italic);
                    this.x -= f;
                    if (bl2) {
                        this.x += f;
                        this.y += f;
                    }
                    g++;
                }
                if (this.strikethrough) {
                    final float mid = this.y + this.fontHeight / 2;
                    FontBatch.addRect(this.x, mid, this.x + g, mid - 1.0F);
                }
                if (this.underlined) {
                    final float base = this.y + this.fontHeight;
                    FontBatch.addRect(this.x - 1, base, this.x + g, base - 1.0F);
                }
                this.x += (int) g;
            }
        }
    }

    @Override
    public boolean apex$layout(
            String text, float x0, float y0, int col, dev.apex.font.GlyphSink out) {
        if ((col & 0xFC000000) == 0) {
            col |= 0xFF000000;
        }
        final float ir = (col >> 16 & 255) / 255.0F,
                ig = (col >> 8 & 255) / 255.0F,
                ib = (col & 255) / 255.0F,
                ia = (col >> 24 & 255) / 255.0F;
        float cr = ir, cg = ig, cb = ib, x = x0;
        boolean bd = false, it = false, ul = false, st = false, ob = false;
        final String chars = dev.apex.font.LayerChars.CHARS;
        final int len = text.length();
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c == 167 && i + 1 < len) {
                final int j =
                        dev.apex.font.LayerChars.CODES.indexOf(
                                Character.toLowerCase(text.charAt(i + 1)));
                if (j == 16) {
                    ob = true;
                    out.obf = true;
                } else if (j < 16) {
                    ob = false;
                    bd = false;
                    st = false;
                    ul = false;
                    it = false;
                    final int k = this.colors[j < 0 || j > 15 ? 15 : j];
                    cr = (k >> 16) / 255.0F;
                    cg = (k >> 8 & 255) / 255.0F;
                    cb = (k & 255) / 255.0F;
                } else if (j == 17) {
                    bd = true;
                } else if (j == 18) {
                    st = true;
                } else if (j == 19) {
                    ul = true;
                } else if (j == 20) {
                    it = true;
                } else {
                    ob = false;
                    bd = false;
                    st = false;
                    ul = false;
                    it = false;
                    cr = ir;
                    cg = ig;
                    cb = ib;
                }
                i++;
                continue;
            }
            final float f = this.unicode ? 0.5F : 1.0F;
            int ci = chars.indexOf(c);
            if (ob && c != ' ' && ci != -1 && !this.unicode) {
                final int w = this.characterWidths[ci];
                for (int t = 0; t < 64; t++) {
                    final int k =
                            java.util.concurrent.ThreadLocalRandom.current()
                                    .nextInt(chars.length());
                    if (k > 0 && this.characterWidths[k] == w && chars.charAt(k) != 0) {
                        ci = k;
                        c = chars.charAt(k);
                        break;
                    }
                }
            }
            float g = 0.0F;
            for (int pass = 0; pass < (bd ? 2 : 1); pass++) {
                final float gx = x + (pass == 1 ? f : 0.0F), skew = it ? 1.0F : 0.0F;
                if (c == ' ') {
                    g = 4.0F;
                } else if (ci != -1 && !this.unicode) {
                    final int u = ci % 16 * 8, v = ci / 16 * 8;
                    out.glyph(
                            this.fontLocation,
                            gx,
                            y0,
                            skew,
                            6.99F,
                            u / 128.0F,
                            v / 128.0F,
                            (u + 6.99F) / 128.0F,
                            (v + 7.99F) / 128.0F,
                            cr,
                            cg,
                            cb,
                            ia);
                    g = this.characterWidths[ci];
                } else if (this.glyphSizes[c] == 0) {
                    g = 0.0F;
                } else {
                    final int packed = this.glyphSizes[c] & 0xFF;
                    final float left = packed >>> 4, right = (packed & 15) + 1;
                    final float u = (c % 16 * 16) + left,
                            v = (c & 255) / 16 * 16,
                            w = right - left - 0.02F;
                    out.glyph(
                            this.getFontPage(c / 256),
                            gx,
                            y0,
                            skew,
                            w / 2.0F,
                            u / 256.0F,
                            v / 256.0F,
                            (u + w) / 256.0F,
                            (v + 15.98F) / 256.0F,
                            cr,
                            cg,
                            cb,
                            ia);
                    g = (right - left) / 2.0F + 1.0F;
                }
            }
            if (bd) {
                g++;
            }
            if (st) {
                final float mid = y0 + this.fontHeight / 2;
                out.rect(x, mid, x + g, mid - 1.0F, cr, cg, cb, ia);
            }
            if (ul) {
                final float base = y0 + this.fontHeight;
                out.rect(x - 1, base, x + g, base - 1.0F, cr, cg, cb, ia);
            }
            x += (int) g;
        }
        return true;
    }
}
