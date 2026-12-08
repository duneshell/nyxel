package dev.apex.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.ApexConfig;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.VideoOptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;

public final class NyxelScreen extends Screen {
    private static final int ACCENT = 0xFF8E7CFF,
            INK = 0xFFE9EAF0,
            DIM = 0xFF8A8FA0,
            FAINT = 0xFF565B6B,
            CARD = 0xF014151B,
            LINE = 0xFF262833;
    private static final String[] HEADS = {"Frame", "Engine", "Camera", "World"};
    private static final int[][] GROUPS = {{0, 1, 2}, {3, 4, 12, 13}, {5, 6}, {8, 7, 9, 10, 11}};
    private static final String[] TIPS = {
        "Its own thread shows a picture at every refresh, so a hitch never freezes the screen. Needs a restart.",
        "Fills in a frame whenever the game has none ready for the next refresh. Needs Hitchless.",
        "Times the game in nanoseconds instead of vanilla's whole milliseconds, so everything that moves 20 times a second advances in even steps.",
        "Chunks are meshed on the GPU. Applies when you leave this screen.",
        "Draws entity models in one GPU call.",
        "Field of view changes while sprinting, under speed effects and when drawing a bow.",
        "The camera tilts when you take damage.",
        "Draws clouds.",
        "Draws the sky, sun, moon and stars.",
        "Draws rain and snow.",
        "Animates water, lava, fire, portals and other textures.",
        "Draws particles.",
        "Other players, mobs and vehicles follow their newest packet with no added delay instead of vanilla's three-tick slide, smoothed between packets.",
        "Shows ping, packet timing, how well the guesses land and how much is being corrected, top right. Network smoothing tunes itself from the same numbers."
    };
    private static final float[] ANIM = new float[ApexConfig.KEYS.length];

    private final Screen parent;
    private boolean changed;
    private long last;
    private int x0, y0, w, colW;

    public NyxelScreen(Screen parent) {
        this.parent = parent;
        for (int i = 0; i < ANIM.length; i++) {
            ANIM[i] = ApexConfig.get(i) ? 1.0F : 0.0F;
        }
    }

    private float sc = 1.0F;

    @Override
    public void init() {
        this.sc = Math.min(1.0F, (this.height - 8) / 256.0F);
        final int vw = (int) (this.width / this.sc), vh = (int) (this.height / this.sc);
        this.w = Math.min(380, vw - 16);
        this.colW = (this.w - 44) / 2;
        this.x0 = (vw - this.w) / 2;
        this.y0 = Math.max(4, (vh - 256) / 2);
    }

    private int rowAt(int mx, int my, boolean act) {
        for (int g = 0, y = this.y0 + 38; g < 4; g++) {
            final int x = this.x0 + 16 + (g / 2) * (this.colW + 12);
            if (g == 2) {
                y = this.y0 + 38;
            }
            y += 14;
            for (final int i : GROUPS[g]) {
                if (mx >= x && mx < x + this.colW && my >= y && my < y + 16) {
                    return i;
                }
                if (act) {
                    row(i, x, y);
                }
                y += 16;
            }
            if (act) {
                text(HEADS[g].toUpperCase(), x + 4, y - GROUPS[g].length * 16 - 10, FAINT);
            }
            y += 6;
        }
        return -1;
    }

    private void row(int i, int x, int y) {
        final float a = ANIM[i];
        text(ApexConfig.LABELS[i].replace(" (restart)", ""), x + 4, y + 4, mix(DIM, INK, a));
        final int sx = x + this.colW - 24, sy = y + 3;
        pill(sx, sy, 20, 10, mix(0xFF2E313D, ACCENT, a));
        pill(sx + 1 + Math.round(a * 10), sy + 1, 8, 8, mix(0xFF9095A6, 0xFFFFFFFF, a));
    }

    private static void pill(int x, int y, int w, int h, int c) {
        GuiElement.fill(x + 1, y, x + w - 1, y + h, c);
        GuiElement.fill(x, y + 1, x + w, y + h - 1, c);
    }

    private static int mix(int a, int b, float t) {
        int r = 0xFF000000;
        for (int s = 0; s < 24; s += 8) {
            final int ca = a >> s & 255, cb = b >> s & 255;
            r |= Math.round(ca + (cb - ca) * t) << s;
        }
        return r;
    }

    private void text(String s, int x, int y, int c) {
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        this.textRenderer.draw(s, (float) x, (float) y, c, false);
        GlStateManager.disableBlend();
    }

    private boolean hit(String s, int rx, int y, int mx, int my) {
        return mx >= rx - this.textRenderer.getWidth(s) - 8
                && mx < rx
                && my >= y - 5
                && my < y + 13;
    }

    private boolean link(String s, int rx, int y, int mx, int my) {
        final int tw = this.textRenderer.getWidth(s);
        final boolean over = hit(s, rx, y, mx, my);
        if (over) {
            pill(rx - tw - 8, y - 5, tw + 8, 18, LINE);
        }
        text(s, rx - tw - 4, y, over ? INK : DIM);
        return over;
    }

    @Override
    public void render(int mx, int my, float tickDelta) {
        this.renderBackground();
        mx = (int) (mx / this.sc);
        my = (int) (my / this.sc);
        GlStateManager.pushMatrix();
        GlStateManager.scalef(this.sc, this.sc, 1.0F);
        final long now = System.nanoTime();
        final float k = this.last == 0L ? 1.0F : Math.min(1.0F, (now - this.last) / 9.0e7F);
        this.last = now;
        for (int i = 0; i < ANIM.length; i++) {
            ANIM[i] += ((ApexConfig.get(i) ? 1.0F : 0.0F) - ANIM[i]) * k;
        }
        final int x = this.x0, y = this.y0, r = x + this.w, b = y + 256;
        GuiElement.fill(x - 1, y - 1, r + 1, b + 1, LINE);
        GuiElement.fill(x, y, r, b, CARD);
        GlStateManager.pushMatrix();
        GlStateManager.scalef(2.0F, 2.0F, 1.0F);
        text("Nyxel", (x + 20) / 2, (y + 12) / 2, INK);
        GlStateManager.popMatrix();
        GuiElement.fill(x + 20, y + 31, x + 34, y + 32, ACCENT);
        final String build = Apex.BUILD;
        text(build, r - 20 - this.textRenderer.getWidth(build), y + 17, FAINT);
        final int hover = rowAt(mx, my, false);
        if (hover >= 0) {
            for (int g = 0, yy = y + 38; g < 4; g++) {
                yy = g == 2 ? y + 52 : yy + 14;
                for (final int i : GROUPS[g]) {
                    if (i == hover) {
                        pill(x + 16 + (g / 2) * (this.colW + 12), yy, this.colW, 16, 0xFF1D1F28);
                    }
                    yy += 16;
                }
                yy += 6;
            }
        }
        rowAt(-1, -1, true);
        GuiElement.fill(x + 20, b - 54, r - 20, b - 53, LINE);
        int ty = b - 47;
        for (final String line :
                this.textRenderer.split(
                        hover >= 0 ? TIPS[hover] : "Hover a setting to read what it does.",
                        this.w - 40)) {
            text(line, x + 20, ty, hover >= 0 ? DIM : FAINT);
            ty += 10;
        }
        link("Done", r - 16, b - 19, mx, my);
        link("Video settings", r - 28 - this.textRenderer.getWidth("Done"), b - 19, mx, my);
        GlStateManager.popMatrix();
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        mx = (int) (mx / this.sc);
        my = (int) (my / this.sc);
        final int i = rowAt(mx, my, false), r = this.x0 + this.w, b = this.y0 + 256;
        final boolean done = hit("Done", r - 16, b - 19, mx, my);
        final boolean video =
                hit("Video settings", r - 28 - this.textRenderer.getWidth("Done"), b - 19, mx, my);
        if (i < 0 && !done && !video) {
            return;
        }
        new ButtonWidget(0, 0, 0, "").playClickSound(this.minecraft.getSoundManager());
        if (i >= 0) {
            ApexConfig.toggle(i);
            this.changed = true;
        } else {
            this.minecraft.openScreen(
                    done ? this.parent : new VideoOptionsScreen(this, this.minecraft.options));
        }
    }

    @Override
    public void removed() {
        if (this.changed) {
            this.changed = false;
            ApexConfig.save();
            if (this.minecraft.world != null && this.minecraft.worldRenderer != null) {
                this.minecraft.worldRenderer.reload();
            }
        }
    }
}
