/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.helper.wings.ui.WardrobeScreen;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/**
 * Wings (Wardrobe), twenty-four pairs to choose from: the settings page. It only switches the wings on and leads to
 * {@link WardrobeScreen}, where every other setting sits beside the model it changes.
 */
public final class WingsModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public WingsModule() {
    }

    @Override
    public String id() {
        return "cyber_wings";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Wings";
    }

    @Override
    public String description() {
        return "Wear one of twenty-four pairs of wings, from cyber to dragon to moon - drawn by your own client, so only you see them";
    }

    @Override
    public int accentColor() {
        return 0xFF19D3FF;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Wings", CyberWings::enabled, () -> {
                    WingSettings settings = ConfigManager.getInstance().get().wardrobe.wings;
                    settings.enabled = !settings.enabled;
                    ConfigManager.getInstance().save();
                }).anchor("rgb_cyber_wings").describe("Draws a pair of wings on your back. Default: off. A cape can "
                        + "be worn with them; while you wear an elytra, the wings are hidden."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Which pair, colours, size and animations, with a preview. Also /sbs wardrobe."),
                SettingRow.label("Only you can see them - they are drawn by your client, not by Hypixel"));
    }

    static void openWardrobe() {
        Minecraft minecraft = Minecraft.getInstance();
        Screen parent = minecraft.gui.screen();
        minecraft.setScreenAndShow(new WardrobeScreen(parent));
    }
}
