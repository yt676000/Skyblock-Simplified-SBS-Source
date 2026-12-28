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
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

/** What is worn on back, tail bone and head (Wardrobe): the switches; the rest is set up in the wardrobe screen. */
public final class WornModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public WornModule() {
    }

    @Override
    public String id() {
        return "back_tail_head";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Back, Tail and Head";
    }

    @Override
    public String description() {
        return "Wear an energy sword, a jetpack, a dragon tail, horns or a halo - drawn by your own client, so only you see them";
    }

    @Override
    public int accentColor() {
        return 0xFFFFC95C;
    }

    private static SBSConfig.WardrobeSettings wardrobe() {
        return ConfigManager.getInstance().get().wardrobe;
    }

    private static SettingRow toggle(String label, java.util.function.Supplier<WornSettings> worn, String description) {
        return SettingRow.toggle(label, () -> worn.get().enabled, () -> {
            worn.get().enabled = !worn.get().enabled;
            ConfigManager.getInstance().save();
        }).describe(description + " Default: off.");
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                toggle("Back", () -> wardrobe().back, "An energy sword or a jetpack. Hidden while you wear an elytra."),
                toggle("Tail", () -> wardrobe().tail, "A dragon tail at the bottom of your back."),
                toggle("Head", () -> wardrobe().head, "Demon horns or a halo."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Which one, colours and size, with a preview. Also /sbs wardrobe."),
                SettingRow.label("Only you can see them - they are drawn by your client, not by Hypixel"));
    }
}
