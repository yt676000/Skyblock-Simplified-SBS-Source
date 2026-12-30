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

/** Light Trail (Wardrobe): the switch; everything else is set up in the wardrobe screen. */
public final class TrailModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public TrailModule() {
    }

    @Override
    public String id() {
        return "light_trail";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.WARDROBE;
    }

    @Override
    public String displayName() {
        return "Light Trail";
    }

    @Override
    public String description() {
        return "Glowing light follows you and fades after a few seconds - drawn by your own client, so only you see it";
    }

    @Override
    public int accentColor() {
        return 0xFF7CF5C8;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Light Trail", LightTrails::enabled, () -> {
                    TrailSettings trail = ConfigManager.getInstance().get().wardrobe.trail;
                    trail.enabled = !trail.enabled;
                    ConfigManager.getInstance().save();
                }).describe("While you move, light stays behind you for a few seconds and then fades. Default: off."),
                SettingRow.button("Open the wardrobe", WingsModule::openWardrobe)
                        .describe("Shape, colours, how long it stays, width and height, with a preview. Also /sbs wardrobe."),
                SettingRow.label("Only you can see it - it is drawn by your client, not by Hypixel"));
    }
}
