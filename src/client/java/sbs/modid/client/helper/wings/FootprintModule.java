/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.List;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

/** Footprints (Wardrobe): the switch; everything else is set up in the wardrobe screen. */
public final class FootprintModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public FootprintModule() {
    }

    @Override
    public String id() {
        return "footprints";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Footprints";
    }

    @Override
    public String description() {
        return "You leave prints of flames, ice or blossoms - drawn by your own client, so only you see them";
    }

    @Override
    public int accentColor() {
        return 0xFFFF9CC2;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Footprints", Footprints::enabled, () -> {
                    FootprintSettings footprints = ConfigManager.getInstance().get().wardrobe.footprints;
                    footprints.enabled = !footprints.enabled;
                    ConfigManager.getInstance().save();
                }).describe("Where you walk, your feet leave prints that fade after about two seconds. Default: off."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Flames, ice or blossoms, colours and how long they last, with a preview. Also "
                                + "/sbs wardrobe."),
                SettingRow.label("Only you can see them - they are drawn by your client, not by Hypixel"));
    }
}
