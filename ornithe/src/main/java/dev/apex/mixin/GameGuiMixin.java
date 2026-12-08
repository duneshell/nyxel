package dev.apex.mixin;

import com.google.common.base.Predicate;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.font.FontBatch;
import dev.apex.misc.FillBatch;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.Window;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameGui.class)
public abstract class GameGuiMixin extends GuiElement {
    @Unique private final FillBatch apex$fills = new FillBatch();

    @Unique private boolean apex$cValid, apex$cUnicode, apex$cHasText;
    @Unique private Object apex$cObjective;
    @Unique private int apex$cVersion, apex$cW, apex$cH, apex$cGen;
    @Unique private int[] apex$cFills;
    @Unique private FontBatch.Mesh apex$cMesh;

    @Inject(
            method =
                    "renderScoreboardObjective(Lnet/minecraft/scoreboard/ScoreboardObjective;Lnet/minecraft/client/render/Window;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void apex$scoreboard(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        if (!FontBatch.usable()) {
            return;
        }
        ci.cancel();
        TextRenderer font = Minecraft.getInstance().textRenderer;
        final boolean unicode = font.getUnicode();
        if (this.apex$cValid
                && this.apex$cObjective == objective
                && this.apex$cVersion == Apex.hudVersion
                && this.apex$cW == window.getWidth()
                && this.apex$cH == window.getHeight()
                && this.apex$cGen == FontBatch.generation
                && this.apex$cUnicode == unicode
                && (!this.apex$cHasText || FontBatch.canReplay(this.apex$cMesh))) {
            this.apex$fills.addAll(this.apex$cFills);
            this.apex$fills.flush();
            if (this.apex$cHasText) {
                GlStateManager.enableAlphaTest();
                FontBatch.replay(this.apex$cMesh);
            }
            return;
        }
        this.apex$cValid = false;
        final int version = Apex.hudVersion;
        Scoreboard scoreboard = objective.getScoreboard();
        Collection<ScoreboardScore> collection = scoreboard.getScores(objective);
        List<ScoreboardScore> list =
                Lists.newArrayList(
                        Iterables.filter(
                                collection,
                                (Predicate<ScoreboardScore>)
                                        score ->
                                                score.getOwner() != null
                                                        && !score.getOwner().startsWith("#")));
        if (list.size() > 15) {
            collection = Lists.newArrayList(Iterables.skip(list, collection.size() - 15));
        } else {
            collection = list;
        }

        int rows = collection.size();
        String[] names = new String[rows];
        String[] values = new String[rows];
        int width = font.getWidth(objective.getDisplayName());
        int idx = 0;
        for (ScoreboardScore score : collection) {
            Team team = scoreboard.getTeamOfMember(score.getOwner());
            String name = Team.getMemberDisplayName(team, score.getOwner());
            String value = Formatting.RED + "" + score.get();
            names[idx] = name;
            values[idx] = value;
            idx++;
            width = Math.max(width, font.getWidth(name + ": " + value));
        }

        int height = rows * font.fontHeight;
        int top = window.getHeight() / 2 + height / 3;
        int margin = 3;
        int left = window.getWidth() - width - margin;
        int right = window.getWidth() - margin + 2;
        String title = objective.getDisplayName();
        int[] ty = new int[rows];
        for (int n = 1; n <= rows; n++) {
            int y = top - n * font.fontHeight;
            ty[n - 1] = y;
            this.apex$fills.add(left - 2, y, right, y + font.fontHeight, 1342177280);
            if (n == rows) {
                this.apex$fills.add(left - 2, y - font.fontHeight - 1, right, y - 1, 1610612736);
                this.apex$fills.add(left - 2, y - 1, right, y, 1342177280);
            }
        }
        final int[] fillCopy = this.apex$fills.snapshot();
        this.apex$fills.flush();
        if (rows == 0) {
            this.apex$store(objective, version, window, unicode, fillCopy, null, false);
            return;
        }
        FontBatch.startRecording();
        FontBatch.holdBegin();
        try {
            for (int n = 1; n <= rows; n++) {
                int y = ty[n - 1];
                font.draw(names[n - 1], left, y, 553648127);
                font.draw(values[n - 1], right - font.getWidth(values[n - 1]), y, 553648127);
                if (n == rows) {
                    font.draw(
                            title,
                            left + width / 2 - font.getWidth(title) / 2,
                            y - font.fontHeight,
                            553648127);
                }
            }
        } finally {
            FontBatch.holdEnd();
        }
        final FontBatch.Mesh mesh = FontBatch.stopRecording();
        if (mesh != null) {
            this.apex$store(objective, version, window, unicode, fillCopy, mesh, true);
        }
    }

    @Unique
    private void apex$store(
            ScoreboardObjective objective,
            int version,
            Window window,
            boolean unicode,
            int[] fills,
            FontBatch.Mesh mesh,
            boolean hasText) {
        this.apex$cObjective = objective;
        this.apex$cVersion = version;
        this.apex$cW = window.getWidth();
        this.apex$cH = window.getHeight();
        this.apex$cGen = FontBatch.generation;
        this.apex$cUnicode = unicode;
        this.apex$cFills = fills;
        this.apex$cMesh = mesh;
        this.apex$cHasText = hasText;
        this.apex$cValid = true;
    }
}
