/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import sbs.modid.client.combat.diana.logic.MythMobTracker;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.skills.fishing.logic.OwnSeaCreatures;
import sbs.modid.client.skills.fishing.model.FishingData;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.List;

/**
 * Health bars for the sea creatures the local player has out ({@link OwnSeaCreatures}): name in its
 * rarity colour, a bar, the health read off the nametag and how long it has been alive. The header
 * shows the count against the configured cap.
 */
public final class SeaCreatureHealthHud {

    private static final int PAD = 5;
    private static final int LINE_GAP = 2;
    private static final int BAR_H = 3;
    private static final int MAX_ROWS = 12;
    private static final int MIN_WIDTH = 130;

    private SeaCreatureHealthHud() {
    }

    private static SBSConfig.FishingSettings cfg() {
        return ConfigManager.getInstance().get().fishing;
    }

    /** Called from the HUD render hook once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        SBSConfig.FishingSettings cfg = cfg();
        if (!cfg.enabled || !cfg.seaCreatureHealthBars || HudLayout.isHidden(HudElement.SEA_CREATURE_HEALTH)) {
            return;
        }
        List<OwnSeaCreatures.Creature> list = OwnSeaCreatures.getInstance().creatures();
        if (list.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int lineH = font.lineHeight + LINE_GAP;
        int rowH = lineH + BAR_H + LINE_GAP;
        int shown = Math.min(list.size(), MAX_ROWS);
        long now = System.currentTimeMillis();

        int contentW = MIN_WIDTH;
        for (int i = 0; i < shown; i++) {
            OwnSeaCreatures.Creature c = list.get(i);
            contentW = Math.max(contentW, font.width(c.name) + 8 + font.width(right(c, now)));
        }
        int width = contentW + PAD * 2;
        int height = PAD * 2 + lineH + shown * rowH - LINE_GAP;

        HudElement.Bounds b = HudElement.SEA_CREATURE_HEALTH.defaultBounds(g.guiWidth(), g.guiHeight());
        int x = Math.round(b.x());
        int y = Math.round(b.y());
        HudLayout.measure(HudElement.SEA_CREATURE_HEALTH, x, y, width, height);
        HudLayout.begin(g, HudElement.SEA_CREATURE_HEALTH);
        FishingHudPanel.panel(g, x, y, width, height, FishingHudPanel.alpha(cfg.hudOpacity));

        int ty = y + PAD;
        int cap = Math.max(1, cfg.seaCreatureCap);
        int headColor = list.size() >= cap ? 0xFFFF5555 : SBSTheme.ACCENT;
        g.text(font, Component.literal("Sea Creatures " + list.size() + "/" + cap), x + PAD, ty, headColor, false);
        ty += lineH;
        for (int i = 0; i < shown; i++) {
            OwnSeaCreatures.Creature c = list.get(i);
            int color = FishingData.rarityOf(c.name).argb() | 0xFF000000;
            g.text(font, Component.literal(c.name), x + PAD, ty, color, false);
            String r = right(c, now);
            g.text(font, Component.literal(r), x + width - PAD - font.width(r), ty, SBSTheme.TEXT, false);
            int barY = ty + font.lineHeight + 1;
            int barW = width - PAD * 2;
            g.fill(x + PAD, barY, x + PAD + barW, barY + BAR_H, 0xFF3A3A3A);
            if (c.maxHealth > 0) {
                double f = Math.max(0, Math.min(1, c.health / c.maxHealth));
                int fillColor = f > 0.5 ? 0xFF55FF55 : f > 0.2 ? 0xFFFFAA00 : 0xFFFF5555;
                g.fill(x + PAD, barY, x + PAD + (int) Math.round(barW * f), barY + BAR_H, fillColor);
            }
            ty += rowH;
        }
        HudLayout.end(g);
    }

    private static String right(OwnSeaCreatures.Creature c, long now) {
        String hp = c.maxHealth > 0 ? MythMobTracker.format(c.health) + "  " : "";
        return hp + OwnSeaCreatures.clock(now - c.spawnedAt);
    }
}
