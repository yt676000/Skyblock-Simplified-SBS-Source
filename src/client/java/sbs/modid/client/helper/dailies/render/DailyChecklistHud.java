/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.perf.Perf;
import sbs.modid.client.helper.dailies.logic.DailyChecklistTracker;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.render.HudCard;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.List;

/**
 * The Daily Checklist card: one row per daily, label left and state right, open rows bright and done
 * rows dimmed (or left out, by the tracker, with "Hide Finished" on).
 *
 * <p>HOT path: reads the tracker's prepared rows and draws them. The only per-frame work is the text
 * widths, which are few and short; the rows themselves change at most once a second.
 */
public final class DailyChecklistHud {

    private static final int PAD = 5;
    private static final int LINE_GAP = 2;
    private static final int COLUMN_GAP = 10;
    private static final int MIN_W = 100;
    private static final Component HEADER = Component.literal("Dailies");
    private static final Component ALL_DONE = Component.literal("All done for today");
    private static final int DONE_COLOR = 0xFF55FF55;
    private static final int DIM_COLOR = 0xFF808080;

    private DailyChecklistHud() {
    }

    /** Called from the HUD render hook once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        if (!DailyChecklistTracker.on() || Minecraft.getInstance().player == null
                || HudLayout.isHidden(HudElement.DAILY_CHECKLIST)) {
            return;
        }
        try (Perf.Section perf = Perf.hud("hud.DailyChecklist")) {
            List<DailyChecklistTracker.Row> rows = DailyChecklistTracker.getInstance().rows();
            if (rows == null) {
                return;
            }
            HudElement.Bounds bounds = HudElement.DAILY_CHECKLIST.defaultBounds(g.guiWidth(), g.guiHeight());
            HudLayout.begin(g, HudElement.DAILY_CHECKLIST);
            draw(g, rows, (int) bounds.x(), (int) bounds.y());
            HudLayout.end(g);
        }
    }

    private static void draw(GuiGraphicsExtractor g, List<DailyChecklistTracker.Row> rows, int x, int y) {
        Font font = Minecraft.getInstance().font;
        int lineH = font.lineHeight + LINE_GAP;
        int labelW = font.width(HEADER);
        int valueW = 0;
        for (int i = 0; i < rows.size(); i++) {
            DailyChecklistTracker.Row row = rows.get(i);
            labelW = Math.max(labelW, font.width(row.label()));
            valueW = Math.max(valueW, font.width(row.value()));
        }
        int lines = rows.isEmpty() ? 1 : rows.size();
        int width = Math.max(MIN_W, PAD * 2 + labelW + COLUMN_GAP + valueW);
        if (rows.isEmpty()) {
            width = Math.max(width, PAD * 2 + font.width(ALL_DONE));
        }
        int height = PAD * 2 + lineH * (lines + 1) - LINE_GAP;
        HudLayout.measure(HudElement.DAILY_CHECKLIST, x, y, width, height);

        HudCard.draw(g, x, y, width, height);
        int ix = x + PAD;
        int iy = y + PAD;
        g.text(font, HEADER, ix, iy, SBSTheme.ACCENT_BRIGHT);
        if (rows.isEmpty()) {
            g.text(font, ALL_DONE, ix, iy + lineH, DONE_COLOR);
            return;
        }
        int right = x + width - PAD;
        for (int i = 0; i < rows.size(); i++) {
            DailyChecklistTracker.Row row = rows.get(i);
            iy += lineH;
            g.text(font, row.label(), ix, iy, row.done() ? DIM_COLOR : SBSTheme.TEXT, false);
            g.text(font, row.value(), right - font.width(row.value()), iy,
                    row.done() ? DONE_COLOR : SBSTheme.ACCENT_BRIGHT, false);
        }
    }
}
