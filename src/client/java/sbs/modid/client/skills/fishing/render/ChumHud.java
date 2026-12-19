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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;
import sbs.modid.client.skills.fishing.logic.ChumCounter;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.theme.SBSTheme;

/** A small movable chip: the Chum icon and how much Chum is in the inventory ({@link ChumCounter}). */
public final class ChumHud {

    private static final int PAD = 4;
    private static final int ICON = 16;
    private static final int GAP = 4;

    private ChumHud() {
    }

    public static void render(GuiGraphicsExtractor g) {
        SBSConfig.FishingSettings cfg = ConfigManager.getInstance().get().fishing;
        if (!cfg.enabled || !cfg.chumCounter || HudLayout.isHidden(HudElement.CHUM_COUNTER)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        int count = ChumCounter.getInstance().count();
        if (player == null || count <= 0 || !cfg.hudVisibility().shouldRender(player, true)) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        ItemStack icon = SkyBlockItemIcons.getInstance().icon(ChumCounter.CHUM_ID, null, 1);
        String text = sbs.modid.client.core.util.NumberDisplay.format(count) + " Chum";
        int width = ICON + GAP + font.width(text) + PAD * 2;
        int height = ICON + PAD * 2;
        HudElement.Bounds b = HudElement.CHUM_COUNTER.defaultBounds(g.guiWidth(), g.guiHeight());
        int x = Math.round(b.x());
        int y = Math.round(b.y());
        HudLayout.measure(HudElement.CHUM_COUNTER, x, y, width, height);
        HudLayout.begin(g, HudElement.CHUM_COUNTER);
        FishingHudPanel.panel(g, x, y, width, height, FishingHudPanel.alpha(cfg.hudOpacity));
        g.item(icon, x + PAD, y + PAD);
        g.text(font, Component.literal(text), x + PAD + ICON + GAP, y + PAD + (ICON - font.lineHeight) / 2,
                SBSTheme.TEXT, false);
        HudLayout.end(g);
    }
}
