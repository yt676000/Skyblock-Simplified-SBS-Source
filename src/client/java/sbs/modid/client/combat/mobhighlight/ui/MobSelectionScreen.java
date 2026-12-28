/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.mobhighlight.ui;

import net.minecraft.client.gui.screens.Screen;
import sbs.modid.client.combat.mobhighlight.model.SkyblockMobCatalog;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.ui.screen.PickListScreen;

/**
 * The Mob Highlight picker: every SkyBlock mob from the wiki catalogue in one searchable tick list.
 * Ticking a row adds the mob's name ("Lapis Zombie") to
 * {@link SBSConfig.MobHighlightSettings#selectedMobs}. The search matches the area too, so typing
 * "Crimson" or "Slayer" narrows the list to those mobs.
 */
public final class MobSelectionScreen extends PickListScreen {

    /** @param parent the screen to return to on close (the settings screen) */
    public MobSelectionScreen(Screen parent) {
        super(parent, new Source("Select Mobs to Highlight", "Search mobs...",
                SkyblockMobCatalog.all().stream().map(mob -> new Entry(mob.name(), mob.area())).toList(),
                () -> cfg().selectedMobs,
                names -> {
                    cfg().selectedMobs.clear();
                    cfg().selectedMobs.addAll(names);
                    ConfigManager.getInstance().save();
                }, true));
    }

    private static SBSConfig.MobHighlightSettings cfg() {
        return ConfigManager.getInstance().get().mobHighlight;
    }
}
