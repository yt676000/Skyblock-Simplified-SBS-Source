/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/** Armour (Wardrobe): the switch; everything else is set up in the wardrobe screen. */
public final class ArmorModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public ArmorModule() {
    }

    @Override
    public String id() {
        return "aurora_armor";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Cosmetic Armour";
    }

    @Override
    public String description() {
        return "Aurora plates, dragon scales or mecha steel in place of the armour you wear - drawn by your own client, so only you see them";
    }

    @Override
    public int accentColor() {
        return 0xFF2A7BFF;
    }

    private static ArmorSettings armor() {
        return ConfigManager.getInstance().get().wardrobe.armor;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Cosmetic Armour", () -> armor().enabled, () -> {
                    armor().enabled = !armor().enabled;
                    ConfigManager.getInstance().save();
                }).anchor("aurora_armour").describe("Draws the Aurora, Dragon, Mecha or Mecha Blades Armour on your player and hides the armour you wear. Your real armour "
                        + "and its stats do not change. You see it in third person and in your inventory. "
                        + "Default: off."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Which one, its pieces, colours and glow, with a preview. Also /sbs wardrobe."),
                SettingRow.label("Only you can see it - it is drawn by your client, not by Hypixel"));
    }
}
