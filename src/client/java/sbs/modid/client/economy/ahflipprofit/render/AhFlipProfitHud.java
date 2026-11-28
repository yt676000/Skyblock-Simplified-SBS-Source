/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig.AhFlipProfitSettings;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipLedger;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipProfitTracker;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.render.HudCard;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * The AH Flip Profit card: session profit, flips sold, profit per flip, best flip, coins held in
 * unsold buys, all-time profit.
 *
 * <p>Island binding: the Auction House is open from any island, so the card is bound to activity
 * instead - it shows once this session has a buy or a sale (or the player chose to always show it).
 * Rows are rebuilt only when the ledger's revision changes, at most once a second; per frame the
 * prepared components are drawn and nothing else.
 */
public final class AhFlipProfitHud {

    private static final int PAD = 6;
    private static final int LINE_GAP = 3;
    private static final int COLUMN_GAP = 10;
    private static final long REBUILD_MS = 1_000L;
    private static final int GREEN = 0xFF57D977;
    private static final int RED = 0xFFFF6B6B;
    private static final Component TITLE = Component.literal("AH Flip Profit");

    private record Row(Component label, Component value, int valueW, int color) {
    }

    private static List<Row> rows = List.of();
    private static int width;
    private static int height;
    private static int builtRevision = -1;
    private static long builtAt;
    private static boolean active;

    private AhFlipProfitHud() {
    }

    private static AhFlipProfitSettings cfg() {
        return ConfigManager.getInstance().get().ahFlipProfit;
    }

    /** Called from the HUD render hook once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        AhFlipProfitSettings settings = cfg();
        if (!settings.enabled || !settings.card || Minecraft.getInstance().player == null
                || HudLayout.isHidden(HudElement.AH_FLIP_PROFIT)) {
            return;
        }
        AhFlipLedger ledger = AhFlipProfitTracker.getInstance().ledger();
        long now = System.currentTimeMillis();
        if (ledger.revision() != builtRevision && now - builtAt >= REBUILD_MS) {
            builtAt = now;
            builtRevision = ledger.revision();
            rebuild(ledger);
        }
        if (!active && !settings.showAlways) {
            return;
        }
        HudElement.Bounds bounds = HudElement.AH_FLIP_PROFIT.defaultBounds(g.guiWidth(), g.guiHeight());
        int x = (int) bounds.x();
        int y = (int) bounds.y();
        HudLayout.begin(g, HudElement.AH_FLIP_PROFIT);
        HudLayout.measure(HudElement.AH_FLIP_PROFIT, x, y, width, height);
        HudCard.draw(g, x, y, width, height);
        Font font = Minecraft.getInstance().font;
        int lineH = font.lineHeight + LINE_GAP;
        int iy = y + PAD;
        g.text(font, TITLE, x + PAD, iy, SBSTheme.ACCENT_BRIGHT);
        iy += lineH;
        int right = x + width - PAD;
        for (Row row : rows) {
            g.text(font, row.label, x + PAD, iy, SBSTheme.TEXT_MUTED);
            g.text(font, row.value, right - row.valueW, iy, row.color);
            iy += lineH;
        }
        HudLayout.end(g);
    }

    private static void rebuild(AhFlipLedger ledger) {
        Font font = Minecraft.getInstance().font;
        AhFlipLedger.Session session = ledger.session();
        AhFlipProfitData data = ledger.data();
        boolean boughtThisSession = false;
        for (AhFlipProfitData.Lot lot : data.open) {
            if (lot.boughtAt >= ledger.sessionStart()) {
                boughtThisSession = true;
                break;
            }
        }
        active = session.flips() > 0 || boughtThisSession;
        List<Row> built = new ArrayList<>();
        built.add(row(font, "Session", coins(session.profit()), session.profit()));
        built.add(row(font, "Flips sold", String.valueOf(session.flips()), 0));
        if (session.flips() > 0) {
            built.add(row(font, "Per flip", coins(session.perFlip()), session.perFlip()));
        }
        if (!data.open.isEmpty()) {
            built.add(row(font, "Held (" + data.open.size() + ")", NumberDisplay.format(ledger.heldCost()), 0));
        }
        built.add(row(font, "All time", coins(data.allTimeProfit), data.allTimeProfit));
        AhFlipLedger.Best best = ledger.allTimeBest();
        if (best != null) {
            built.add(row(font, "Best of all time", best.name() + " " + coins(best.profit()), best.profit()));
        }
        int labelW = 0;
        int valueW = 0;
        for (Row row : built) {
            labelW = Math.max(labelW, font.width(row.label));
            valueW = Math.max(valueW, row.valueW);
        }
        rows = List.copyOf(built);
        width = PAD * 2 + Math.max(font.width(TITLE), labelW + COLUMN_GAP + valueW);
        height = PAD * 2 + (font.lineHeight + LINE_GAP) * (1 + rows.size()) - LINE_GAP;
    }

    private static Row row(Font font, String label, String value, long sign) {
        int color = sign > 0 ? GREEN : sign < 0 ? RED : SBSTheme.TEXT;
        return new Row(Component.literal(label), Component.literal(value), font.width(value), color);
    }

    /** {@code +1.2M}, {@code -400k}. */
    public static String coins(long value) {
        return (value > 0 ? "+" : "") + NumberDisplay.format(value);
    }
}
