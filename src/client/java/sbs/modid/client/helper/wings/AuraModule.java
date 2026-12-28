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

/** Sparkle Aura (Wardrobe): the switch; everything else is set up in the wardrobe screen. */
public final class AuraModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public AuraModule() {
    }

    @Override
    public String id() {
        return "sparkle_aura";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Sparkle Aura";
    }

    @Override
    public String description() {
        return "Particles float around you - drawn by your own client, so only you see them";
    }

    @Override
    public int accentColor() {
        return 0xFF38F0FF;
    }

    private static AuraSettings aura() {
        return ConfigManager.getInstance().get().wardrobe.aura;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Sparkle Aura", () -> aura().enabled, () -> {
                    aura().enabled = !aura().enabled;
                    ConfigManager.getInstance().save();
                }).describe("Stars, snowflakes, hearts or flames float in the 3x3 blocks around you. You see "
                        + "them in third person and in the previews. Default: off."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Shape, colours, amount, size, reach and speed, with a preview. Also /sbs wardrobe."),
                SettingRow.label("Only you can see it - it is drawn by your client, not by Hypixel"));
    }
}
