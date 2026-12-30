/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.dungeons.splits.logic.SplitRun;
import sbs.modid.client.dungeons.splits.model.SplitRows;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.render.HudCard;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The splits card: floor, one row per section, total. The rows are built and measured once per client
 * tick by {@code DungeonSplits}; a frame only draws them.
 */
public final class DungeonSplitsHud {

    private static final int PAD = 6;
    private static final int COLUMN_GAP = 8;
    private static final int LINE_GAP = 3;
    private static final int FASTER = 0xFF55FF55;
    private static final int SLOWER = 0xFFFF5555;

    private record Cell(Component text, int width, int color) {
        static Cell of(Font font, String text, int color) {
            return new Cell(Component.literal(text), font.width(text), color);
        }
    }

    private record Line(Cell name, Cell middle, Cell right, boolean framed) {
    }

    private record Card(Cell title, List<Line> lines, int width, int rightWidth) {
    }

    private static Card card;

    private DungeonSplitsHud() {
    }

    public static void clear() {
        card = null;
    }

    /** Rebuilds the card. Client tick only. */
    public static void update(SplitRun run, Map<String, Long> best, long nowMs) {
        Font font = Minecraft.getInstance().font;
        Cell title = Cell.of(font, "Splits  " + run.plan().floor(), SBSTheme.ACCENT_BRIGHT);
        List<Line> lines = new ArrayList<>();
        int names = 0;
        // Both columns are at least a time wide, so the card keeps its size when a section ends.
        int middles = font.width("00:00.00");
        int rights = middles;
        for (SplitRows.Row row : SplitRows.of(run, best, nowMs)) {
            boolean running = row.state() == SplitRows.State.RUNNING;
            boolean ahead = row.state() == SplitRows.State.AHEAD;
            int middleColor = switch (row.tone()) {
                case FASTER -> FASTER;
                case SLOWER -> SLOWER;
                case NONE -> SBSTheme.TEXT;
            };
            Line line = new Line(
                    Cell.of(font, row.name(), running ? SBSTheme.ACCENT : ahead ? SBSTheme.TEXT_MUTED : SBSTheme.TEXT),
                    Cell.of(font, row.middle(), middleColor),
                    Cell.of(font, row.right(), running || ahead ? SBSTheme.TEXT_MUTED : SBSTheme.TEXT),
                    running);
            names = Math.max(names, line.name().width());
            middles = Math.max(middles, line.middle().width());
            rights = Math.max(rights, line.right().width());
            lines.add(line);
        }
        int width = PAD * 2 + Math.max(title.width(), names + COLUMN_GAP + middles + COLUMN_GAP + rights);
        card = new Card(title, List.copyOf(lines), width, rights);
    }

    /** Whether the card is on screen; the F7 phase card stands down for it, as it shows the same times. */
    public static boolean visible() {
        return card != null && ConfigManager.getInstance().get().dungeonSplits.enabled
                && !HudLayout.isHidden(HudElement.DUNGEON_SPLITS);
    }

    /** Called from the HUD render hook once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        if (Minecraft.getInstance().player == null || !visible()) {
            return;
        }
        Card shown = card;
        Font font = Minecraft.getInstance().font;
        HudElement.Bounds bounds = HudElement.DUNGEON_SPLITS.defaultBounds(g.guiWidth(), g.guiHeight());
        int x = (int) bounds.x();
        int y = (int) bounds.y();
        int lineHeight = font.lineHeight + LINE_GAP;
        int height = PAD * 2 + lineHeight * (shown.lines().size() + 1) - LINE_GAP;
        HudLayout.begin(g, HudElement.DUNGEON_SPLITS);
        HudLayout.measure(HudElement.DUNGEON_SPLITS, x, y, shown.width(), height);
        HudCard.draw(g, x, y, shown.width(), height);
        draw(g, font, shown.title(), x + PAD, y + PAD);
        int right = x + shown.width() - PAD;
        int middle = right - shown.rightWidth() - COLUMN_GAP;
        int lineY = y + PAD + lineHeight;
        for (int i = 0; i < shown.lines().size(); i++) {
            Line line = shown.lines().get(i);
            if (line.framed()) {
                SciFiRender.ring(g, x + PAD - 3, lineY - 2, shown.width() - PAD * 2 + 6, lineHeight, 0,
                        SBSTheme.ACCENT);
            }
            draw(g, font, line.name(), x + PAD, lineY);
            draw(g, font, line.middle(), middle - line.middle().width(), lineY);
            draw(g, font, line.right(), right - line.right().width(), lineY);
            lineY += lineHeight;
        }
        HudLayout.end(g);
    }

    private static void draw(GuiGraphicsExtractor g, Font font, Cell cell, int x, int y) {
        if (cell.width() > 0) {
            g.text(font, cell.text(), x, y, cell.color());
        }
    }
}
